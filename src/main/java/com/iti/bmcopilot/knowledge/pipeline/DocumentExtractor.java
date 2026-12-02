package com.iti.bmcopilot.knowledge.pipeline;

import com.iti.bmcopilot.knowledge.DocumentFormat;

/** Stage 1: turn raw bytes into page- or section-level text segments. */
public interface DocumentExtractor {
    DocumentFormat format();

    ExtractedDocument extract(byte[] content, String filename);
}
