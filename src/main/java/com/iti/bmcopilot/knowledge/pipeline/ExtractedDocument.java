package com.iti.bmcopilot.knowledge.pipeline;

import java.util.List;

/** Output of the extraction stage: title, version and page/section segments. */
public record ExtractedDocument(String title, String version, int pageCount, List<Segment> segments) {
    /**
     * @param pageNumber page number for paginated formats (PDF), otherwise null
     * @param section    heading path for structured formats (Markdown), or detected heading in a PDF page
     */
    public record Segment(Integer pageNumber, String section, String text) {
    }
}
