package com.iti.bmcopilot.ai;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.iti.bmcopilot.common.JsonSupport;
import com.iti.bmcopilot.retrieval.TextTerms;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Deterministic stand-in for a chat model, so that the whole pipeline (prompting, JSON parsing,
 * citation validation, refusal) can run and be tested without network access.
 * For {@link LlmPurpose#ANSWER} it extracts the source sentences (or list items) that best match the
 * question and cites them. It never adds facts that are not in the sources. Other purposes return
 * "{}" (no additional findings), leaving the agents' deterministic checks in charge.
 *
 * <p>Scoring: each question term found in a sentence adds its idf weight; a term found only in the
 * passage's section heading adds 0.8x, only in the document title 0.4x; each adjacent pair of
 * question terms found together in the sentence adds a phrase bonus.
 */
public class OfflineLlmGateway implements LlmGateway {

    private static final int MAX_SENTENCES = 4;

    @Override
    public LlmResult chat(LlmCall call) {
        long start = System.nanoTime();
        String text = call.purpose() == LlmPurpose.ANSWER && call.offlineHint() instanceof OfflineAnswerHint hint
                ? answer(hint) : "{}";
        long latency = (System.nanoTime() - start) / 1_000_000;
        int promptTokens = SpringAiLlmGateway.estimate(call.systemPrompt() + call.userPrompt());
        return new LlmResult(text, modelName(), promptTokens, SpringAiLlmGateway.estimate(text), latency);
    }

    @Override
    public String modelName() {
        return "offline-extractive";
    }

    String answer(OfflineAnswerHint hint) {
        List<String> qList = new ArrayList<>(TextTerms.salientTerms(hint.question()));
        if (qList.isEmpty()) {
            qList = new ArrayList<>(TextTerms.distinctTerms(hint.question()));
        }
        Set<String> qTerms = new LinkedHashSet<>(qList);
        List<String> qPairs = new ArrayList<>();
        List<String> ordered = TextTerms.terms(hint.question());
        for (int i = 0; i + 1 < ordered.size(); i++) {
            qPairs.add(ordered.get(i) + " " + ordered.get(i + 1));
        }

        List<Candidate> candidates = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        int order = 0;
        for (OfflineAnswerHint.Source source : hint.sources()) {
            Set<String> sectionTerms = TextTerms.distinctTerms(source.section());
            Set<String> titleTerms = TextTerms.distinctTerms(source.title());
            for (String unit : units(source.text())) {
                if (unit.length() < 12 || unit.startsWith("[removed") || !seen.add(unit)) {
                    continue;
                }
                candidates.add(new Candidate(source.id(), unit, TextTerms.terms(unit), sectionTerms, titleTerms, order++));
            }
        }
        Map<String, Integer> df = new HashMap<>();
        for (Candidate c : candidates) {
            for (String t : qTerms) {
                if (c.termSet.contains(t)) {
                    df.merge(t, 1, Integer::sum);
                }
            }
        }
        int n = Math.max(1, candidates.size());
        for (Candidate c : candidates) {
            double score = 0;
            int direct = 0;
            int sectionHits = 0;
            for (String t : qTerms) {
                double idf = Math.log(1.0 + (double) n / df.getOrDefault(t, 1));
                if (c.termSet.contains(t)) {
                    direct++;
                    score += idf;
                } else if (c.section.contains(t)) {
                    sectionHits++;
                    score += 0.8 * idf;
                } else if (c.title.contains(t)) {
                    score += 0.4 * idf;
                }
            }
            String joined = String.join(" ", c.terms);
            for (String pair : qPairs) {
                if (joined.contains(pair)) {
                    score += 1.5;
                }
            }
            c.direct = direct + sectionHits;
            c.score = score;
        }
        double top = candidates.stream().filter(c -> c.direct > 0).mapToDouble(c -> c.score).max().orElse(0);
        List<Candidate> best = candidates.stream()
                .filter(c -> c.direct > 0 && c.score >= 0.75 * top)
                .sorted(Comparator.comparingDouble((Candidate c) -> -c.score).thenComparingInt(c -> c.order))
                .limit(MAX_SENTENCES)
                .sorted(Comparator.comparingInt(c -> c.order))
                .toList();

        ObjectNode node = JsonSupport.MAPPER.createObjectNode();
        if (best.isEmpty() || top < 1.0) {
            node.put("answer", "");
            node.putArray("citations");
            node.put("insufficient", true);
            return node.toString();
        }
        StringBuilder sb = new StringBuilder();
        Set<String> cited = new LinkedHashSet<>();
        for (Candidate c : best) {
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            String text = c.text.startsWith("- ") ? c.text.substring(2) : c.text;
            sb.append(text).append(" [").append(c.sourceId).append(']');
            cited.add(c.sourceId);
        }
        node.put("answer", sb.toString());
        ArrayNode arr = node.putArray("citations");
        cited.forEach(arr::add);
        node.put("insufficient", false);
        return node.toString();
    }

    /**
     * Splits a passage into sentences. A list item is its own unit, except that a line ending with ":"
     * is kept together with the list items that follow it (e.g. "Required documents: - ID - salary letter").
     */
    static List<String> units(String text) {
        List<String> out = new ArrayList<>();
        StringBuilder lead = null;
        int items = 0;
        for (String line : text.split("\\n+")) {
            String l = line.strip();
            if (l.isEmpty()) {
                continue;
            }
            boolean listItem = l.startsWith("- ") || l.matches("\\d+\\.\\s.*");
            if (listItem && lead != null && items < 8) {
                lead.append(' ').append(l.startsWith("- ") ? l.substring(2) : l);
                items++;
                continue;
            }
            if (lead != null) {
                out.add(lead.toString());
                lead = null;
            }
            if (listItem) {
                out.add(l);
                continue;
            }
            String[] sentences = l.split("(?<=[.!?])(?<!\\b\\d\\.)\\s+(?=[A-Z0-9])");
            for (int i = 0; i < sentences.length; i++) {
                String s = sentences[i].strip();
                if (s.isBlank()) {
                    continue;
                }
                if (i == sentences.length - 1 && s.endsWith(":")) {
                    lead = new StringBuilder(s);
                    items = 0;
                } else {
                    out.add(s);
                }
            }
        }
        if (lead != null) {
            out.add(lead.toString());
        }
        return out;
    }

    private static final class Candidate {
        final String sourceId;
        final String text;
        final List<String> terms;
        final Set<String> termSet;
        final Set<String> section;
        final Set<String> title;
        final int order;
        int direct;
        double score;

        Candidate(String sourceId, String text, List<String> terms, Set<String> section, Set<String> title, int order) {
            this.sourceId = sourceId;
            this.text = text;
            this.terms = terms;
            this.termSet = new LinkedHashSet<>(terms);
            this.section = section;
            this.title = title;
            this.order = order;
        }
    }
}
