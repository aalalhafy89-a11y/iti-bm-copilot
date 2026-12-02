package com.iti.bmcopilot.retrieval;

import java.util.Set;

/**
 * Whether retrieved passages are strong enough to answer from.
 *
 * @param termCoverage fraction of the question's salient terms present in the top passages
 * @param missingTerms salient terms not found in any passage
 */
public record EvidenceAssessment(boolean sufficient, double bestSimilarity, double termCoverage,
                                 Set<String> missingTerms, String reason) {
}
