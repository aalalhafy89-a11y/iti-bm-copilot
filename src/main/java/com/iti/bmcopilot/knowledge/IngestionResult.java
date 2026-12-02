package com.iti.bmcopilot.knowledge;

import java.util.List;

public record IngestionResult(String filename, Status status, Long documentId, String title, int pages, int chunks,
                              int suspiciousChunks, List<StageTiming> stages, String message) {
    public enum Status { INGESTED, DUPLICATE, FAILED }

    public record StageTiming(String stage, long durationMs, String detail) {
    }
}
