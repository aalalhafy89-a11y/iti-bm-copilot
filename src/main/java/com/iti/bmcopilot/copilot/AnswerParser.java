package com.iti.bmcopilot.copilot;

import com.fasterxml.jackson.databind.JsonNode;
import com.iti.bmcopilot.common.JsonSupport;
import com.iti.bmcopilot.retrieval.RetrievedPassage;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses the model's JSON answer leniently (small local models sometimes wrap JSON in prose or
 * code fences) and validates every citation against the sources actually provided.
 */
@Component
public class AnswerParser {
    private static final Pattern MARKER = Pattern.compile("\\[(S\\d{1,2})]");

    public DraftAnswer parse(String modelOutput, SourceSet sources) {
        String answer;
        boolean insufficient;
        Set<String> ids = new LinkedHashSet<>();
        JsonNode node = extractJson(modelOutput);
        if (node != null && node.has("answer")) {
            answer = node.path("answer").asText("").strip();
            insufficient = node.path("insufficient").asBoolean(false);
            node.path("citations").forEach(c -> ids.add(c.asText().strip().replace("[", "").replace("]", "")));
        } else {
            answer = modelOutput == null ? "" : modelOutput.strip();
            insufficient = answer.isEmpty() || answer.toUpperCase().contains("INSUFFICIENT");
        }
        Matcher m = MARKER.matcher(answer);
        while (m.find()) {
            ids.add(m.group(1));
        }
        List<Citation> citations = new ArrayList<>();
        List<String> invalid = new ArrayList<>();
        for (String id : ids) {
            RetrievedPassage p = sources.byId().get(id);
            if (p == null) {
                invalid.add(id);
            } else {
                citations.add(Citation.of(id, p));
            }
        }
        if (answer.isEmpty()) {
            insufficient = true;
        }
        return new DraftAnswer(answer, citations, insufficient, invalid);
    }

    static JsonNode extractJson(String text) {
        if (text == null) {
            return null;
        }
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return null;
        }
        try {
            return JsonSupport.MAPPER.readTree(text.substring(start, end + 1));
        } catch (Exception e) {
            return null;
        }
    }
}
