package com.iti.bmcopilot.knowledge.pipeline;

import com.iti.bmcopilot.ai.EmbeddingGateway;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/** Stage 4: embed chunks in batches. The document title and section are prepended for context. */
@Component
public class ChunkEmbedder {
    private static final int BATCH = 16;
    private final EmbeddingGateway embeddings;

    public ChunkEmbedder(EmbeddingGateway embeddings) {
        this.embeddings = embeddings;
    }

    public List<float[]> embed(String title, List<TextChunk> chunks) {
        List<float[]> out = new ArrayList<>(chunks.size());
        for (int i = 0; i < chunks.size(); i += BATCH) {
            List<String> batch = chunks.subList(i, Math.min(chunks.size(), i + BATCH)).stream()
                    .map(c -> embeddingText(title, c))
                    .toList();
            out.addAll(embeddings.embedAll(batch));
        }
        return out;
    }

    public String modelName() {
        return embeddings.modelName();
    }

    static String embeddingText(String title, TextChunk c) {
        return title + (c.section() != null ? " - " + c.section() : "") + "\n" + c.text();
    }
}
