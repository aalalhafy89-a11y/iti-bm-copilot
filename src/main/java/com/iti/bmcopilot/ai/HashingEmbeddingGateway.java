package com.iti.bmcopilot.ai;

import com.iti.bmcopilot.retrieval.TextTerms;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.CRC32;

/**
 * Deterministic, dependency-free embedding used in offline mode and tests:
 * signed feature hashing of stemmed unigrams and bigrams, L2-normalised.
 * It captures lexical rather than true semantic similarity; the real semantic
 * models are used when {@code copilot.ai.provider} is ollama or openai.
 */
public class HashingEmbeddingGateway implements EmbeddingGateway {
    private final int dimensions;

    public HashingEmbeddingGateway(int dimensions) {
        this.dimensions = dimensions;
    }

    @Override
    public float[] embed(String text) {
        float[] v = new float[dimensions];
        List<String> terms = TextTerms.terms(text);
        for (int i = 0; i < terms.size(); i++) {
            add(v, terms.get(i), 1.0f);
            if (i + 1 < terms.size()) {
                add(v, terms.get(i) + "_" + terms.get(i + 1), 0.5f);
            }
        }
        double norm = 0;
        for (float f : v) {
            norm += f * f;
        }
        if (norm == 0) {
            v[0] = 1f;
            return v;
        }
        float n = (float) Math.sqrt(norm);
        for (int i = 0; i < v.length; i++) {
            v[i] /= n;
        }
        return v;
    }

    @Override
    public List<float[]> embedAll(List<String> texts) {
        return texts.stream().map(this::embed).toList();
    }

    @Override
    public String modelName() {
        return "offline-hashing-" + dimensions;
    }

    private void add(float[] v, String feature, float weight) {
        CRC32 crc = new CRC32();
        crc.update(feature.getBytes(StandardCharsets.UTF_8));
        long h = crc.getValue();
        int idx = (int) (h % dimensions);
        float sign = ((h >> 20) & 1) == 0 ? 1f : -1f;
        v[idx] += sign * weight;
    }
}
