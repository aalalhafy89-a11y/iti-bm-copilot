package com.iti.bmcopilot.ai;

import java.util.List;

/** Embedding model abstraction. All vectors have {@code copilot.ai.embedding-dimensions} dimensions. */
public interface EmbeddingGateway {
    float[] embed(String text);

    List<float[]> embedAll(List<String> texts);

    String modelName();
}
