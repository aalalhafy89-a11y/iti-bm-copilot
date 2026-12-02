package com.iti.bmcopilot.ai;

import java.util.List;

/** Structured context for the offline answer generator. */
public record OfflineAnswerHint(String question, List<Source> sources) {
    public record Source(String id, String text, String title, String section) {
    }
}
