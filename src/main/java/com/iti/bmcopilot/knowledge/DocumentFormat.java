package com.iti.bmcopilot.knowledge;

import java.util.Locale;
import java.util.Optional;

public enum DocumentFormat {
    PDF, MARKDOWN;

    public static Optional<DocumentFormat> fromFilename(String filename) {
        String f = filename == null ? "" : filename.toLowerCase(Locale.ROOT);
        if (f.endsWith(".pdf")) {
            return Optional.of(PDF);
        }
        if (f.endsWith(".md") || f.endsWith(".markdown")) {
            return Optional.of(MARKDOWN);
        }
        return Optional.empty();
    }
}
