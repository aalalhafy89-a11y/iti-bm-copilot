package com.iti.bmcopilot.retrieval;

import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Decides if there is enough evidence to answer. Both conditions must hold:
 * <ol>
 *   <li>the best semantic similarity is at least {@code min-semantic-similarity}, and</li>
 *   <li>at least {@code min-term-coverage} of the question's salient terms occur in the
 *       non-suspicious retrieved passages (so a question about an unknown product is refused
 *       even if generic words like "fee" match).</li>
 * </ol>
 */
@Component
public class EvidenceAssessor {
    private final RetrievalProperties props;

    public EvidenceAssessor(RetrievalProperties props) {
        this.props = props;
    }

    public EvidenceAssessment assess(String question, List<RetrievedPassage> passages) {
        List<RetrievedPassage> usable = passages.stream().filter(p -> !p.suspicious()).toList();
        if (usable.isEmpty()) {
            return new EvidenceAssessment(false, 0, 0, TextTerms.salientTerms(question), "No relevant passages were found");
        }
        double best = usable.stream().mapToDouble(RetrievedPassage::semanticSimilarity).max().orElse(0);
        Set<String> salient = TextTerms.salientTerms(question);
        Set<String> evidenceTerms = new HashSet<>();
        for (RetrievedPassage p : usable) {
            evidenceTerms.addAll(TextTerms.distinctTerms(p.documentTitle() + " " + (p.section() == null ? "" : p.section()) + " " + p.content()));
        }
        Set<String> missing = new LinkedHashSet<>();
        for (String t : salient) {
            if (!evidenceTerms.contains(t)) {
                missing.add(t);
            }
        }
        double coverage = salient.isEmpty() ? 0 : 1.0 - (double) missing.size() / salient.size();
        if (salient.isEmpty()) {
            return new EvidenceAssessment(false, best, 0, missing, "The question has no specific terms to search for");
        }
        if (best < props.minSemanticSimilarity()) {
            return new EvidenceAssessment(false, best, coverage, missing,
                    String.format("Best passage similarity %.2f is below the %.2f threshold", best, props.minSemanticSimilarity()));
        }
        if (coverage < props.minTermCoverage()) {
            return new EvidenceAssessment(false, best, coverage, missing,
                    "The documents do not cover: " + String.join(", ", missing));
        }
        return new EvidenceAssessment(true, best, coverage, missing, "Sufficient evidence");
    }
}
