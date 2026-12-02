package com.iti.bmcopilot.retrieval;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Tokenisation helpers shared by keyword search, evidence checks and the offline models. */
public final class TextTerms {

    private static final Set<String> STOPWORDS = Set.of(
            "a", "an", "the", "and", "or", "but", "if", "then", "of", "to", "in", "on", "for", "by", "with", "at",
            "from", "as", "is", "are", "was", "were", "be", "been", "being", "do", "does", "did", "can", "could",
            "should", "would", "will", "shall", "may", "might", "must", "have", "has", "had", "it", "its", "this",
            "that", "these", "those", "i", "you", "he", "she", "we", "they", "me", "my", "our", "your", "their",
            "what", "which", "who", "whom", "whose", "when", "where", "why", "how", "there", "here", "about",
            "into", "than", "so", "not", "no", "yes", "any", "all", "some", "please", "tell", "explain", "know",
            "need", "want", "much", "many", "also", "just", "get", "give", "very", "via", "per", "each",
            "other", "such", "only", "own", "same", "too", "up", "down", "out", "over", "under", "again", "s",
            "long", "take", "takes", "taken", "happen", "happens", "able", "way", "ways", "someone", "something");

    /** Very common domain words that alone do not show that a document answers a question. */
    private static final Set<String> GENERIC_DOMAIN = Set.of(
            "bank", "banque", "misr", "customer", "client", "branch", "employee", "service", "policy", "procedure",
            "rule", "requir", "process", "inform", "detail", "option", "use", "allow", "current", "new", "make");

    private TextTerms() {
    }

    public static String normalize(String text) {
        if (text == null) {
            return "";
        }
        return Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
    }

    /** Lower-cased word tokens (letters/digits), stopwords removed, lightly stemmed. */
    public static List<String> terms(String text) {
        List<String> out = new ArrayList<>();
        for (String raw : normalize(text).split("[^\\p{L}\\p{N}]+")) {
            if (raw.isEmpty() || STOPWORDS.contains(raw)) {
                continue;
            }
            String stem = stem(raw);
            stem = SYNONYMS.getOrDefault(stem, stem);
            if (!stem.isEmpty()) {
                out.add(stem);
            }
        }
        return out;
    }

    public static Set<String> distinctTerms(String text) {
        return new LinkedHashSet<>(terms(text));
    }

    /** Terms that carry the specific meaning of a question (generic banking words removed). */
    public static Set<String> salientTerms(String text) {
        Set<String> result = new LinkedHashSet<>();
        // customer/account identifiers and bare numbers say nothing about which policy applies
        String withoutIds = text == null ? "" : text.replaceAll("\\b[A-Za-z]{2,6}-\\d{3,}\\b", " ");
        for (String t : terms(withoutIds)) {
            if (!GENERIC_DOMAIN.contains(t) && t.length() > 1 && t.chars().noneMatch(Character::isDigit)) {
                result.add(t);
            }
        }
        return result;
    }

    /** Synonyms folded onto one canonical term after stemming (question wording vs. document wording). */
    private static final java.util.Map<String, String> SYNONYMS = java.util.Map.of(
            "cost", "fee", "price", "fee", "charg", "fee", "pric", "fee");

    /** A small suffix-stripping stemmer, sufficient for matching plural and verb forms. */
    public static String stem(String w) {
        if (w.length() <= 3 || w.chars().allMatch(Character::isDigit)) {
            return w;
        }
        String[] suffixes = {"ations", "ation", "ments", "ment", "ings", "ing", "ies", "ied", "ers", "er",
                "ness", "ity", "ed", "es", "s", "ly", "al", "e"};
        for (String suf : suffixes) {
            if (w.endsWith(suf) && w.length() - suf.length() >= 3) {
                String base = w.substring(0, w.length() - suf.length());
                if (suf.equals("ies") || suf.equals("ied")) {
                    base = base + "y";
                } else if (base.endsWith("e") && base.length() > 4) {
                    base = base.substring(0, base.length() - 1); // requirements -> require -> requir
                }
                return base;
            }
        }
        return w;
    }
}
