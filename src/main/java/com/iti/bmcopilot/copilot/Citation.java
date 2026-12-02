package com.iti.bmcopilot.copilot;

import com.iti.bmcopilot.retrieval.RetrievedPassage;

/** A reference from an answer to the exact document and page/section that supports it. */
public record Citation(String sourceId, long documentId, String documentTitle, String sourceFilename,
                       String documentVersion, Integer pageNumber, String section, String location, String snippet) {

    public static Citation of(String sourceId, RetrievedPassage p) {
        String snippet = p.content().length() > 240 ? p.content().substring(0, 240) + "..." : p.content();
        return new Citation(sourceId, p.documentId(), p.documentTitle(), p.sourceFilename(), p.documentVersion(),
                p.pageNumber(), p.section(), p.location(), snippet);
    }
}
