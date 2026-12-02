package com.iti.bmcopilot.ai;

import org.springframework.ai.embedding.EmbeddingModel;

import java.util.List;

/** Real embeddings through Spring AI (e.g. Ollama nomic-embed-text, OpenAI text-embedding-3-small @768). */
public class SpringAiEmbeddingGateway implements EmbeddingGateway {
    private final EmbeddingModel model;
    private final int dimensions;
    private final String name;

    public SpringAiEmbeddingGateway(EmbeddingModel model, int dimensions, String name) {
        this.model = model;
        this.dimensions = dimensions;
        this.name = name;
    }

    @Override
    public float[] embed(String text) {
        return check(model.embed(text));
    }

    @Override
    public List<float[]> embedAll(List<String> texts) {
        return model.embed(texts).stream().map(this::check).toList();
    }

    @Override
    public String modelName() {
        return name;
    }

    private float[] check(float[] v) {
        if (v.length != dimensions) {
            throw new IllegalStateException("Embedding model returned " + v.length + " dimensions, expected " + dimensions
                    + ". Use a 768-dimension model or change copilot.ai.embedding-dimensions and the schema.");
        }
        return v;
    }
}
