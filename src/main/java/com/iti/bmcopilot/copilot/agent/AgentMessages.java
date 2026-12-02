package com.iti.bmcopilot.copilot.agent;

import com.iti.bmcopilot.copilot.Citation;
import com.iti.bmcopilot.copilot.DraftAnswer;
import com.iti.bmcopilot.retrieval.EvidenceAssessment;
import com.iti.bmcopilot.retrieval.RetrievedPassage;
import com.iti.bmcopilot.servicerequest.RequestCategory;

import java.util.List;
import java.util.Map;

/** Typed messages exchanged between the orchestrator and the agents. */
public final class AgentMessages {
    private AgentMessages() {
    }

    // ---- Knowledge Retrieval Agent ----
    public record RetrievalTask(String question, int topK) {
    }

    public record RetrievalResult(List<RetrievedPassage> passages, EvidenceAssessment evidence, int iterations,
                                  List<String> queriesTried, String terminationReason) {
    }

    // ---- Policy Validation Agent ----
    public enum ValidationPhase { PRE_ANSWER, POST_ANSWER }

    public enum Verdict { SUPPORTED, INSUFFICIENT_EVIDENCE, AMBIGUOUS, UNSUPPORTED_CLAIMS }

    public record ValidationTask(ValidationPhase phase, String question, RetrievalResult retrieval, DraftAnswer draft) {
    }

    public record ValidationResult(Verdict verdict, List<String> missingInformation, List<String> unsupportedClaims,
                                   List<String> clarificationQuestions, List<String> notes) {
    }

    // ---- Request Preparation Agent ----
    public record PreparationTask(String question, ValidationResult validation, List<Citation> citations) {
    }

    /**
     * A suggested draft. It is never persisted by the agent: the employee must review it and create the
     * request through the normal API, and a supervisor must approve it before anything executes.
     */
    public record RequestDraftProposal(RequestCategory category, String title, Map<String, String> fields,
                                       List<String> missingFields, String rationale, List<Citation> supportingCitations,
                                       boolean requiresSupervisorApproval) {
    }
}
