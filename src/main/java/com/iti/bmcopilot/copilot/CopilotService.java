package com.iti.bmcopilot.copilot;

import com.iti.bmcopilot.audit.AiUsageRepository;
import com.iti.bmcopilot.common.JsonSupport;
import com.iti.bmcopilot.common.RunContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

/** Entry point for questions: runs the orchestrator and records the interaction with its token usage and cost. */
@Service
public class CopilotService {
    private static final Logger log = LoggerFactory.getLogger(CopilotService.class);

    private final CopilotOrchestrator orchestrator;
    private final CopilotInteractionRepository interactions;
    private final AiUsageRepository usage;

    public CopilotService(CopilotOrchestrator orchestrator, CopilotInteractionRepository interactions,
                          AiUsageRepository usage) {
        this.orchestrator = orchestrator;
        this.interactions = interactions;
        this.usage = usage;
    }

    public CopilotAnswer ask(String username, String question, boolean prepareRequest) {
        String runId = RunContext.currentRunId();
        if ("no-run".equals(runId)) {
            runId = RunContext.newRunId();
        }
        String id = runId;
        long start = System.nanoTime();
        CopilotAnswer answer = RunContext.withRunId(id, () -> orchestrator.ask(id, username, question.strip(), prepareRequest));
        long latency = (System.nanoTime() - start) / 1_000_000;
        long tokens = usage.sumTokensByRunId(id);
        BigDecimal cost = usage.sumCostByRunId(id);
        answer = answer.withUsage(new CopilotAnswer.Usage(tokens, cost, latency));
        interactions.save(new CopilotInteraction(id, username, question, answer.answer(), answer.refused(),
                answer.refusalReason(), answer.mode().name(), JsonSupport.toJson(answer.citations()), (int) tokens, cost, latency));
        log.info("copilot_answer outcome={} mode={} citations={} tokens={} costUsd={} latencyMs={}",
                answer.outcome(), answer.mode(), answer.citations().size(), tokens, cost, latency);
        return answer;
    }
}
