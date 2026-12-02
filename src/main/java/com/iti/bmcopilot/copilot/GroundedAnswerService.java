package com.iti.bmcopilot.copilot;

import com.iti.bmcopilot.retrieval.EvidenceAssessment;
import com.iti.bmcopilot.retrieval.EvidenceAssessor;
import com.iti.bmcopilot.retrieval.HybridRetriever;
import com.iti.bmcopilot.retrieval.RetrievedPassage;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * The ordinary, non-agent path: hybrid retrieval -> evidence check -> grounded answer -> citation check.
 * The orchestrator falls back to this when any agent step fails or times out.
 */
@Service
public class GroundedAnswerService {
    public static final String REFUSAL_PREFIX = "I cannot answer this from the approved documents.";

    private final HybridRetriever retriever;
    private final EvidenceAssessor assessor;
    private final AnswerComposer composer;

    public GroundedAnswerService(HybridRetriever retriever, EvidenceAssessor assessor, AnswerComposer composer) {
        this.retriever = retriever;
        this.assessor = assessor;
        this.composer = composer;
    }

    public Result answer(String runId, String username, String question) {
        List<RetrievedPassage> passages = retriever.retrieve(question);
        EvidenceAssessment evidence = assessor.assess(question, passages);
        if (!evidence.sufficient()) {
            return new Result(null, evidence.reason());
        }
        DraftAnswer draft = composer.compose(runId, username, "FallbackAnswer", question, SourceSet.of(passages), List.of());
        if (!draft.grounded()) {
            return new Result(null, draft.insufficient() ? "The sources do not contain the answer"
                    : "The generated answer could not be verified against the sources");
        }
        return new Result(draft, null);
    }

    public record Result(DraftAnswer draft, String refusalReason) {
    }
}
