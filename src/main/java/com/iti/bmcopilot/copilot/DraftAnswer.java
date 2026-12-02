package com.iti.bmcopilot.copilot;

import java.util.List;

/**
 * A model-produced answer after parsing and citation validation.
 *
 * @param invalidCitations citation ids the model used that were not among the provided sources
 */
public record DraftAnswer(String text, List<Citation> citations, boolean insufficient, List<String> invalidCitations) {
    public boolean grounded() {
        return !insufficient && text != null && !text.isBlank() && !citations.isEmpty() && invalidCitations.isEmpty();
    }
}
