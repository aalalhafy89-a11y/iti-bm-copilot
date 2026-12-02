package com.iti.bmcopilot.retrieval;

/**
 * A chunk returned by hybrid retrieval with the signals used to rank it.
 *
 * @param semanticRank 1-based rank in the vector search list, or 0 if absent
 * @param keywordRank  1-based rank in the full-text search list, or 0 if absent
 * @param fusedScore   Reciprocal Rank Fusion score
 */
public record RetrievedPassage(long chunkId, long documentId, String documentTitle, String sourceFilename,
                               String documentVersion, Integer pageNumber, String section, String content,
                               boolean suspicious, double semanticSimilarity, int semanticRank, int keywordRank,
                               double fusedScore) {

    /** Human-readable citation location, e.g. "page 3" or "section: Fees > Replacement". */
    public String location() {
        if (pageNumber != null) {
            return "page " + pageNumber;
        }
        return section != null ? "section: " + section : "document";
    }

    public RetrievedPassage withFusion(double semanticSimilarity, int semanticRank, int keywordRank, double fusedScore) {
        return new RetrievedPassage(chunkId, documentId, documentTitle, sourceFilename, documentVersion, pageNumber,
                section, content, suspicious, semanticSimilarity, semanticRank, keywordRank, fusedScore);
    }
}
