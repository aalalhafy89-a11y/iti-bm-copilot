package com.iti.bmcopilot.copilot;

import com.iti.bmcopilot.common.RunContext;
import com.iti.bmcopilot.copilot.CopilotAnswer.AgentStep;
import com.iti.bmcopilot.copilot.CopilotAnswer.Mode;
import com.iti.bmcopilot.copilot.CopilotAnswer.Outcome;
import com.iti.bmcopilot.copilot.agent.AgentContext;
import com.iti.bmcopilot.copilot.agent.AgentMessages.PreparationTask;
import com.iti.bmcopilot.copilot.agent.AgentMessages.RequestDraftProposal;
import com.iti.bmcopilot.copilot.agent.AgentMessages.RetrievalResult;
import com.iti.bmcopilot.copilot.agent.AgentMessages.RetrievalTask;
import com.iti.bmcopilot.copilot.agent.AgentMessages.ValidationPhase;
import com.iti.bmcopilot.copilot.agent.AgentMessages.ValidationResult;
import com.iti.bmcopilot.copilot.agent.AgentMessages.ValidationTask;
import com.iti.bmcopilot.copilot.agent.AgentMessages.Verdict;
import com.iti.bmcopilot.copilot.agent.FaultInjector;
import com.iti.bmcopilot.copilot.agent.KnowledgeRetrievalAgent;
import com.iti.bmcopilot.copilot.agent.OrchestratorProperties;
import com.iti.bmcopilot.copilot.agent.PolicyValidationAgent;
import com.iti.bmcopilot.copilot.agent.RequestPreparationAgent;
import com.iti.bmcopilot.retrieval.RetrievalProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Coordinates the agents:
 * <pre>
 * 1. KnowledgeRetrievalAgent   -> passages + evidence             (iterates up to max-iterations)
 * 2. PolicyValidationAgent     -> PRE_ANSWER: insufficient? ambiguous?  -> refuse / ask to clarify
 * 3. AnswerComposer            -> draft answer with [S#] citations
 * 4. PolicyValidationAgent     -> POST_ANSWER: unsupported claims? -> one revision, then refuse
 * 5. RequestPreparationAgent   -> optional structured draft proposal (never persisted)
 * </pre>
 * Each step runs with a per-step timeout and the whole run with a total time budget. Any exception
 * or timeout switches to {@link GroundedAnswerService} (ordinary retrieval and answering).
 */
@Service
public class CopilotOrchestrator {
    private static final Logger log = LoggerFactory.getLogger(CopilotOrchestrator.class);
    private static final List<String> REQUEST_INTENT = List.of("request", "replace", "replacement", "block", "reactivat",
            "reset", "submit", "open a ticket", "statement for", "certificate for", "unlock");

    private final KnowledgeRetrievalAgent retrievalAgent;
    private final PolicyValidationAgent validationAgent;
    private final RequestPreparationAgent preparationAgent;
    private final AnswerComposer composer;
    private final GroundedAnswerService fallback;
    private final ExecutorService executor;
    private final OrchestratorProperties props;
    private final RetrievalProperties retrievalProps;
    private final FaultInjector faults;
    private final PromptInjectionDetector injectionDetector;

    public CopilotOrchestrator(KnowledgeRetrievalAgent retrievalAgent, PolicyValidationAgent validationAgent,
                               RequestPreparationAgent preparationAgent, AnswerComposer composer,
                               GroundedAnswerService fallback, ExecutorService agentExecutor,
                               OrchestratorProperties props, RetrievalProperties retrievalProps, FaultInjector faults,
                               PromptInjectionDetector injectionDetector) {
        this.retrievalAgent = retrievalAgent;
        this.validationAgent = validationAgent;
        this.preparationAgent = preparationAgent;
        this.composer = composer;
        this.fallback = fallback;
        this.executor = agentExecutor;
        this.props = props;
        this.retrievalProps = retrievalProps;
        this.faults = faults;
        this.injectionDetector = injectionDetector;
    }

    public CopilotAnswer ask(String runId, String username, String rawQuestion, boolean prepareRequest) {
        AgentContext ctx = new AgentContext(runId, username, props.maxIterations());
        List<AgentStep> trace = new ArrayList<>();
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(props.totalTimeoutMs());
        String effective = rawQuestion;
        if (injectionDetector.isSuspicious(rawQuestion)) {
            // drop instruction-like sentences; only the factual part of the question is searched and answered
            effective = injectionDetector.sanitize(rawQuestion).replace("[removed: instruction-like content]", "").strip();
            log.warn("prompt_injection_in_question runId={}", runId);
            trace.add(new AgentStep("InputGuard", "FLAGGED", 0,
                    "Instruction-like text removed from the question; answering strictly from documents"));
            if (effective.length() < 3) {
                return refusal(runId, "The question only contained instructions to the assistant", null, trace, Mode.ORCHESTRATED, null);
            }
        }
        final String question = effective;
        try {
            RetrievalResult retrieval = step(trace, deadline, retrievalAgent.name(),
                    () -> retrievalAgent.run(new RetrievalTask(question, retrievalProps.topK()), ctx),
                    r -> r.passages().size() + " passages, " + r.iterations() + " iteration(s), " + r.terminationReason());

            ValidationResult pre = step(trace, deadline, validationAgent.name() + "[pre]",
                    () -> validationAgent.run(new ValidationTask(ValidationPhase.PRE_ANSWER, question, retrieval, null), ctx),
                    v -> v.verdict().name());
            if (pre.verdict() == Verdict.INSUFFICIENT_EVIDENCE) {
                return refusal(runId, retrieval.evidence().reason(), pre, trace, Mode.ORCHESTRATED, null)
                        .withRequestDraft(prepareIfAsked(prepareRequest, question, pre, ctx, trace, deadline));
            }
            if (pre.verdict() == Verdict.AMBIGUOUS) {
                return new CopilotAnswer(runId, Outcome.CLARIFICATION_NEEDED, null, List.of(), null,
                        pre.clarificationQuestions(), pre, prepareIfAsked(prepareRequest, question, pre, ctx, trace, deadline),
                        Mode.ORCHESTRATED, null, trace, null);
            }

            SourceSet sources = SourceSet.of(retrieval.passages());
            List<String> corrections = new ArrayList<>();
            DraftAnswer draft = null;
            ValidationResult post = null;
            for (int iteration = 1; iteration <= props.maxIterations(); iteration++) {
                List<String> notes = List.copyOf(corrections);
                draft = step(trace, deadline, "AnswerComposer",
                        () -> composer.compose(runId, username, "AnswerComposer", question, sources, notes),
                        d -> d.insufficient() ? "model reported insufficient evidence" : d.citations().size() + " citation(s)");
                DraftAnswer current = draft;
                post = step(trace, deadline, validationAgent.name() + "[post]",
                        () -> validationAgent.run(new ValidationTask(ValidationPhase.POST_ANSWER, question, retrieval, current), ctx),
                        v -> v.verdict().name() + (v.unsupportedClaims().isEmpty() ? "" : " " + v.unsupportedClaims()));
                if (post.verdict() != Verdict.UNSUPPORTED_CLAIMS) {
                    break;
                }
                corrections = post.unsupportedClaims();
            }
            if (post.verdict() == Verdict.INSUFFICIENT_EVIDENCE) {
                return refusal(runId, "The sources do not contain the answer", post, trace, Mode.ORCHESTRATED, null);
            }
            if (post.verdict() == Verdict.UNSUPPORTED_CLAIMS || !draft.grounded()) {
                return refusal(runId, "The answer could not be fully supported by the documents: "
                        + String.join("; ", post.unsupportedClaims()), post, trace, Mode.ORCHESTRATED, null);
            }

            RequestDraftProposal proposal = null;
            if (prepareRequest || hasRequestIntent(question)) {
                DraftAnswer answered = draft;
                ValidationResult validated = post;
                proposal = step(trace, deadline, preparationAgent.name(),
                        () -> preparationAgent.run(new PreparationTask(question, validated, answered.citations()), ctx),
                        p -> p.category() + ", missing " + p.missingFields());
            }
            return new CopilotAnswer(runId, Outcome.ANSWERED, draft.text(), draft.citations(), null, List.of(), post,
                    proposal, Mode.ORCHESTRATED, null, trace, null);
        } catch (AgentStepException e) {
            log.warn("orchestration_failed runId={} step={} reason={} -> fallback", runId, e.step, e.getMessage());
            return runFallback(runId, username, question, trace, e.step + ": " + e.getMessage());
        }
    }

    /** Even without an answer, an explicitly requested draft is prepared (it is only a proposal). */
    private RequestDraftProposal prepareIfAsked(boolean prepareRequest, String question, ValidationResult validation,
                                                AgentContext ctx, List<AgentStep> trace, long deadline) {
        if (!prepareRequest) {
            return null;
        }
        return step(trace, deadline, preparationAgent.name(),
                () -> preparationAgent.run(new PreparationTask(question, validation, List.of()), ctx),
                p -> p.category() + ", missing " + p.missingFields());
    }

    private CopilotAnswer runFallback(String runId, String username, String question, List<AgentStep> trace, String reason) {
        long start = System.nanoTime();
        try {
            GroundedAnswerService.Result r = fallback.answer(runId, username, question);
            trace.add(new AgentStep("FallbackRetrievalAnswer", "OK", ms(start), r.draft() != null ? "answered" : "refused"));
            if (r.draft() == null) {
                return refusal(runId, r.refusalReason(), null, trace, Mode.FALLBACK, reason);
            }
            return new CopilotAnswer(runId, Outcome.ANSWERED, r.draft().text(), r.draft().citations(), null, List.of(),
                    null, null, Mode.FALLBACK, reason, trace, null);
        } catch (RuntimeException e) {
            trace.add(new AgentStep("FallbackRetrievalAnswer", "FAILED", ms(start), e.getMessage()));
            log.error("fallback_failed runId={}", runId, e);
            return refusal(runId, "The copilot is temporarily unavailable", null, trace, Mode.FALLBACK, reason);
        }
    }

    private CopilotAnswer refusal(String runId, String reason, ValidationResult validation, List<AgentStep> trace,
                                  Mode mode, String fallbackReason) {
        String text = GroundedAnswerService.REFUSAL_PREFIX + " " + reason
                + ". Please check with your supervisor or the official product guide.";
        return new CopilotAnswer(runId, Outcome.REFUSED, null, List.of(), text, List.of(), validation, null, mode,
                fallbackReason, trace, null);
    }

    /** Runs one agent step on a worker thread with the per-step timeout and remaining total budget. */
    private <T> T step(List<AgentStep> trace, long deadline, String name, Supplier<T> body, Function<T, String> summary) {
        long remainingMs = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
        if (remainingMs <= 0) {
            trace.add(new AgentStep(name, "SKIPPED", 0, "total time budget exhausted"));
            throw new AgentStepException(name, "total time budget exhausted");
        }
        long timeout = Math.min(props.stepTimeoutMs(), remainingMs);
        String runId = RunContext.currentRunId();
        String agentName = name.replaceAll("\\[.*]", "");
        long start = System.nanoTime();
        Future<T> future = executor.submit(() -> RunContext.withRunId(runId, () -> {
            faults.check(agentName);
            return body.get();
        }));
        try {
            T result = future.get(timeout, TimeUnit.MILLISECONDS);
            trace.add(new AgentStep(name, "OK", ms(start), summary.apply(result)));
            log.info("agent_step agent={} status=OK durationMs={}", name, ms(start));
            return result;
        } catch (TimeoutException e) {
            future.cancel(true);
            trace.add(new AgentStep(name, "TIMEOUT", ms(start), "exceeded " + timeout + " ms"));
            throw new AgentStepException(name, "timed out after " + timeout + " ms");
        } catch (ExecutionException e) {
            String msg = e.getCause() != null ? e.getCause().getMessage() : e.getMessage();
            trace.add(new AgentStep(name, "FAILED", ms(start), msg));
            throw new AgentStepException(name, msg);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            trace.add(new AgentStep(name, "INTERRUPTED", ms(start), "interrupted"));
            throw new AgentStepException(name, "interrupted");
        }
    }

    static boolean hasRequestIntent(String question) {
        String q = question.toLowerCase(Locale.ROOT);
        return REQUEST_INTENT.stream().anyMatch(q::contains) && q.matches(".*\\bcust-\\d{6}\\b.*");
    }

    private static long ms(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }

    static final class AgentStepException extends RuntimeException {
        final String step;

        AgentStepException(String step, String message) {
            super(message);
            this.step = step;
        }
    }
}
