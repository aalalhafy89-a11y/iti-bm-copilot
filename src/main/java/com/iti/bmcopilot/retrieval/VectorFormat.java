package com.iti.bmcopilot.retrieval;

/** Formats embeddings as pgvector literals ("[0.1,0.2,...]") to be bound as a parameter and cast with ::vector. */
public final class VectorFormat {
    private VectorFormat() {
    }

    public static String toLiteral(float[] v) {
        StringBuilder sb = new StringBuilder(v.length * 10).append('[');
        for (int i = 0; i < v.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            float f = v[i];
            if (Float.isNaN(f) || Float.isInfinite(f)) {
                throw new IllegalArgumentException("Invalid embedding value");
            }
            sb.append(f);
        }
        return sb.append(']').toString();
    }
}
