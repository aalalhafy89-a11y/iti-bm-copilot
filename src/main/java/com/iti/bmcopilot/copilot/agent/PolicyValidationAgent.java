package com.iti.bmcopilot.copilot.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.iti.bmcopilot.ai.LlmCall;
import com.iti.bmcopilot.ai.LlmPurpose;
import com.iti.bmcopilot.ai.LlmResult;
import com.iti.bmcopilot.common.JsonSupport;
import com.iti.bmcopilot.copilot.Citation;
import com.iti.bmcopilot.copilot.DraftAnswer;
import com.iti.bmcopilot.copilot.PromptBuilder;
import com.iti.bmcopilot.copilot.SourceSet;
import com.iti.bmcopilot.copilot.agent.AgentMessages.ValidationPhase;
import com.iti.bmcopilot.copilot.agent.AgentMessages.ValidationResult;
import com.iti.bmcopilot.copilot.agent.AgentMessages.ValidationTask;
import com.iti.bmcopilot.copilot.agent.AgentMessages.Verdict;
import com.iti.bmcopilot.retrieval.RetrievedPassage;
import com.iti.bmcopilot.retrieval.TextTerms;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Checks the evidence and the draft answer.
 * PRE_ANSWER: is the evidence sufficient, and is the question specific enough?
 * POST_ANSWER: are all figures in the draft present in the cited sources, are citations valid,
 * and (with a real model) does an LLM review find unsupported statements?
 * Single pass per phase, at most one model call.
 */
@Component
public class PolicyValidationAgent implements Agent<ValidationTask, ValidationResult> {

    /** Attributes whose value depends on the exact product. */
    private static final Set<String> QUANTITATIVE = Set.of("fee", "limit", "rate", "interest", "minimum", "maximum",
            "cost", "charg", "price", "commission", "return", "tenor", "period");
    /** Product nouns and the qualifiers that make them specific. */
    private static final Map<String, Set<String>> QUALIFIERS = Map.of(
            "card", Set.of("debit", "credit", "prepaid", "classic", "gold", "platinum", "titanium", "meeza", "virtual", "payroll"),
            "account", Set.of("current", "saving", "savings", "payroll", "youth", "junior", "dollar", "usd", "foreign", "dormant"),
            "loan", Set.of("personal", "car", "auto", "mortgage", "home", "secured", "cash"),
            "certificate", Set.of("three", "3", "five", "5", "year", "platinum", "variable", "fixed", "monthly", "quarterly"));

    private static final Pattern NUMBER = Pattern.compile("\\d+(?:[.,]\\d+)*");

    private final ToolBox tools;
    private final PromptBuilder prompts;

    public PolicyValidationAgent(ToolBox tools, PromptBuilder prompts) {
        this.tools = tools;
        this.prompts = prompts;
    }

    @Override
    public String name() {
        return "PolicyValidationAgent";
    }

    @Override
    public Set<AgentTool> allowedTools() {
        return Set.of(AgentTool.LLM_REVIEW);
    }

    @Override
    public String terminationCondition() {
        return "Single pass per phase; returns a verdict after rule checks and at most one model review";
    }

    @Override
    public ValidationResult run(ValidationTask task, AgentContext ctx) {
        return task.phase() == ValidationPhase.PRE_ANSWER ? preAnswer(task) : postAnswer(task, ctx);
    }

    private ValidationResult preAnswer(ValidationTask task) {
        List<String> notes = new ArrayList<>();
        long suspicious = task.retrieval().passages().stream().filter(RetrievedPassage::suspicious).count();
        if (suspicious > 0) {
            notes.add(suspicious + " retrieved passage(s) contained instruction-like text and were excluded");
        }
        var evidence = task.retrieval().evidence();
        if (!evidence.sufficient()) {
            List<String> missing = evidence.missingTerms().isEmpty() ? List.of(evidence.reason())
                    : List.of("No approved document covers: " + String.join(", ", evidence.missingTerms()));
            return new ValidationResult(Verdict.INSUFFICIENT_EVIDENCE, missing, List.of(), List.of(), notes);
        }
        List<String> clarifications = ambiguity(task.question(), task.retrieval().passages());
        if (!clarifications.isEmpty()) {
            return new ValidationResult(Verdict.AMBIGUOUS, List.of("The question does not identify the exact product"),
                    List.of(), clarifications, notes);
        }
        return new ValidationResult(Verdict.SUPPORTED, List.of(), List.of(), List.of(), notes);
    }

    private ValidationResult postAnswer(ValidationTask task, AgentContext ctx) {
        DraftAnswer draft = task.draft();
        List<String> notes = new ArrayList<>();
        List<String> unsupported = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        if (draft == null || draft.insufficient()) {
            return new ValidationResult(Verdict.INSUFFICIENT_EVIDENCE,
                    List.of("The model reported that the sources do not answer the question"), List.of(), List.of(), notes);
        }
        if (!draft.invalidCitations().isEmpty()) {
            unsupported.add("Citations to unknown sources: " + String.join(", ", draft.invalidCitations()));
        }
        if (draft.citations().isEmpty()) {
            unsupported.add("The answer has no citations");
        }
        // Every figure in the answer must appear in at least one cited passage.
        String citedText = draft.citations().stream().map(c -> passageText(task, c)).collect(Collectors.joining(" "));
        Set<String> citedNumbers = numbers(citedText);
        for (String n : numbers(stripMarkers(draft.text()))) {
            if (!citedNumbers.contains(n)) {
                unsupported.add("Figure '" + n + "' does not appear in the cited sources");
            }
        }
        if (!tools.modelIsOffline() && unsupported.isEmpty()) {
            llmReview(task, ctx, unsupported, missing, notes);
        }
        Verdict verdict = unsupported.isEmpty() ? Verdict.SUPPORTED : Verdict.UNSUPPORTED_CLAIMS;
        return new ValidationResult(verdict, missing, unsupported, List.of(), notes);
    }

    private void llmReview(ValidationTask task, AgentContext ctx, List<String> unsupported, List<String> missing,
                           List<String> notes) {
        SourceSet sources = SourceSet.of(task.retrieval().passages());
        LlmResult result = tools.review(this, new LlmCall(ctx.runId(), ctx.username(), name(), LlmPurpose.POLICY_REVIEW,
                PromptBuilder.REVIEW_SYSTEM_PROMPT, prompts.reviewUserPrompt(task.question(), task.draft().text(), sources), null));
        String text = result.text();
        int s = text.indexOf('{');
        int e = text.lastIndexOf('}');
        if (s < 0 || e <= s) {
            notes.add("Model review returned no structured result; rule checks only");
            return;
        }
        try {
            JsonNode node = JsonSupport.MAPPER.readTree(text.substring(s, e + 1));
            node.path("unsupportedClaims").forEach(n -> {
                if (!n.asText().isBlank()) {
                    unsupported.add(n.asText());
                }
            });
            node.path("missingInformation").forEach(n -> {
                if (!n.asText().isBlank()) {
                    missing.add(n.asText());
                }
            });
        } catch (Exception ex) {
            notes.add("Model review output could not be parsed; rule checks only");
        }
    }

    static List<String> ambiguity(String question, List<RetrievedPassage> passages) {
        Set<String> terms = TextTerms.distinctTerms(question);
        boolean asksQuantity = terms.stream().anyMatch(QUANTITATIVE::contains);
        Set<String> salient = TextTerms.salientTerms(question);
        List<String> questions = new ArrayList<>();
        if (salient.size() <= 1) {
            questions.add("Could you give more detail? Which product or service is the customer asking about?");
            return questions;
        }
        if (!asksQuantity) {
            return questions;
        }
        Set<String> rawWords = new LinkedHashSet<>(List.of(TextTerms.normalize(question).split("[^\\p{L}\\p{N}]+")));
        for (Map.Entry<String, Set<String>> e : QUALIFIERS.entrySet()) {
            String noun = e.getKey();
            boolean mentions = terms.contains(noun) || rawWords.contains(noun) || rawWords.contains(noun + "s");
            boolean qualified = e.getValue().stream().anyMatch(q -> rawWords.contains(q) || terms.contains(TextTerms.stem(q)));
            long docs = passages.stream().map(RetrievedPassage::documentId).distinct().count();
            if (mentions && !qualified && docs >= 2) {
                questions.add("Which type of " + noun + " is it (for example " + String.join(", ",
                        e.getValue().stream().sorted().limit(4).toList()) + ")? The figures differ by product.");
            }
        }
        return questions;
    }

    private static String passageText(ValidationTask task, Citation c) {
        return SourceSet.of(task.retrieval().passages()).byId().getOrDefault(c.sourceId(), null) instanceof RetrievedPassage p
                ? p.content() : c.snippet();
    }

    static Set<String> numbers(String text) {
        Set<String> out = new LinkedHashSet<>();
        Matcher m = NUMBER.matcher(text == null ? "" : text);
        while (m.find()) {
            out.add(m.group().replace(",", ""));
        }
        return out;
    }

    private static String stripMarkers(String text) {
        return text == null ? "" : text.replaceAll("\\[S\\d{1,2}]", "");
    }
}
