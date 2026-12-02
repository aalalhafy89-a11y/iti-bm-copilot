package com.iti.bmcopilot.retrieval;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "copilot.retrieval")
public record RetrievalProperties(int topK, int candidatePool, int rrfK, double minSemanticSimilarity,
                                  double minTermCoverage) {
}
