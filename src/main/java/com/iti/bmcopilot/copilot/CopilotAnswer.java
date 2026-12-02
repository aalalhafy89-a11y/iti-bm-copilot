package com.iti.bmcopilot.copilot;

import com.iti.bmcopilot.copilot.agent.AgentMessages;

import java.math.BigDecimal;
import java.util.List;

/** The copilot's response to one question. */
public record CopilotAnswer(String runId, Outcome outcome, String answer, List<Citation> citations,
                            String refusalReason, List<String> clarificationQuestions,
                            AgentMessages.ValidationResult validation, AgentMessages.RequestDraftProposal requestDraft,
                            Mode mode, String fallbackReason, List<AgentStep> agentTrace, Usage usage) {

    public enum Outcome { ANSWERED, REFUSED, CLARIFICATION_NEEDED }

    public enum Mode { ORCHESTRATED, FALLBACK }

    public record AgentStep(String agent, String status, long durationMs, String summary) {
    }

    public record Usage(long totalTokens, BigDecimal estimatedCostUsd, long latencyMs) {
    }

    public boolean refused() {
        return outcome == Outcome.REFUSED;
    }

    public CopilotAnswer withRequestDraft(AgentMessages.RequestDraftProposal draft) {
        return new CopilotAnswer(runId, outcome, answer, citations, refusalReason, clarificationQuestions, validation,
                draft, mode, fallbackReason, agentTrace, usage);
    }

    public CopilotAnswer withUsage(Usage usage) {
        return new CopilotAnswer(runId, outcome, answer, citations, refusalReason, clarificationQuestions, validation,
                requestDraft, mode, fallbackReason, agentTrace, usage);
    }
}
