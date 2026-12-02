package com.iti.bmcopilot.knowledge.pipeline;

import com.iti.bmcopilot.knowledge.KnowledgeProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Stage 3: split each page/section into overlapping chunks of roughly {@code chunkSizeWords} words,
 * cutting on sentence boundaries. Chunks never cross a page or section, so every chunk has
 * a precise citation location.
 */
@Component
public class TextChunker {
    static final int MIN_CHUNK_CHARS = 40;
    private final int size;
    private final int overlap;

    @Autowired
    public TextChunker(KnowledgeProperties props) {
        this(props.chunkSizeWords(), props.chunkOverlapWords());
    }

    public TextChunker(int size, int overlap) {
        if (size < 20 || overlap < 0 || overlap >= size) {
            throw new IllegalArgumentException("Invalid chunk size/overlap");
        }
        this.size = size;
        this.overlap = overlap;
    }

    public List<TextChunk> chunk(ExtractedDocument doc) {
        List<TextChunk> chunks = new ArrayList<>();
        for (ExtractedDocument.Segment seg : doc.segments()) {
            for (String piece : split(seg.text())) {
                if (piece.length() < MIN_CHUNK_CHARS) {
                    continue; // cover pages, stray headings
                }
                chunks.add(new TextChunk(chunks.size(), seg.pageNumber(), seg.section(), piece));
            }
        }
        return chunks;
    }

    List<String> split(String text) {
        String[] sentences = text.split("(?<=[.!?])(?<!\\b\\d\\.)\\s+(?=[A-Z0-9\\-(])|\\n\\s*\\n|\\n(?=- |\\d+\\. )");
        List<String> result = new ArrayList<>();
        List<String> window = new ArrayList<>();
        int words = 0;
        for (String raw : sentences) {
            String s = raw.strip();
            if (s.isEmpty()) {
                continue;
            }
            int w = countWords(s);
            if (words + w > size && !window.isEmpty()) {
                result.add(String.join("\n", window));
                // keep trailing sentences up to `overlap` words as context for the next chunk
                List<String> carry = new ArrayList<>();
                int carried = 0;
                for (int i = window.size() - 1; i >= 0; i--) {
                    int cw = countWords(window.get(i));
                    if (carried + cw > overlap) {
                        break;
                    }
                    carry.add(0, window.get(i));
                    carried += cw;
                }
                window = carry;
                words = carried;
            }
            window.add(s);
            words += w;
        }
        if (!window.isEmpty()) {
            String last = String.join("\n", window);
            if (result.isEmpty() || !result.get(result.size() - 1).endsWith(last)) {
                result.add(last);
            }
        }
        return result;
    }

    private static int countWords(String s) {
        return s.isBlank() ? 0 : s.trim().split("\\s+").length;
    }
}
