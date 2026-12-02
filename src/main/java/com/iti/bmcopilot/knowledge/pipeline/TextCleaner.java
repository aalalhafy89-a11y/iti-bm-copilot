package com.iti.bmcopilot.knowledge.pipeline;

import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.List;

/** Stage 2: normalise extracted text (unicode, hyphenation, page furniture, markdown syntax, whitespace). */
@Component
public class TextCleaner {

    public ExtractedDocument clean(ExtractedDocument doc) {
        List<ExtractedDocument.Segment> cleaned = doc.segments().stream()
                .map(s -> new ExtractedDocument.Segment(s.pageNumber(), s.section(), clean(s.text())))
                .filter(s -> !s.text().isBlank())
                .toList();
        return new ExtractedDocument(doc.title(), doc.version(), doc.pageCount(), cleaned);
    }

    public String clean(String text) {
        String t = Normalizer.normalize(text, Normalizer.Form.NFKC);
        t = t.replaceAll("[\\p{Cntrl}&&[^\\n\\t]]", " ");
        t = t.replaceAll("(?m)^\\s*(Page|PAGE)\\s+\\d+(\\s+of\\s+\\d+)?\\s*$", "");
        t = t.replaceAll("(?m)^\\s*SYNTHETIC TRAINING DOCUMENT.*$", "");
        t = t.replaceAll("(?mi)^\\s*(version|effective date|owner|classification)\\s*:.*$", ""); // document-control metadata
        t = t.replaceAll("(\\p{L})-\\n(\\p{L})", "$1$2");          // de-hyphenate line breaks
        t = t.replaceAll("\\s*[\u2022\u25CF\u25AA]\\s*", "\n- ");        // PDF bullet glyphs -> "- "
        t = t.replaceAll("(?<![.:;!?])[ \\t]*\\n(?![ \\t]*(\\n|- |\\d+\\. ))", " "); // re-join wrapped lines
        t = t.replaceAll("\\*\\*|__|`", "");                          // markdown emphasis / code ticks
        t = t.replaceAll("(?m)^\\s*[-*+]\\s+", "- ");                  // normalise bullets
        t = t.replaceAll("(?m)^\\s*\\|?\\s*:?-{3,}.*$", "");          // table separator rows
        t = t.replaceAll("\\|", " ; ");                               // table cells
        t = t.replaceAll("[ \\t]+", " ");
        t = t.replaceAll("\\n{3,}", "\n\n");
        return t.strip();
    }
}
