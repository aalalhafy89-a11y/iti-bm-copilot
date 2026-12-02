package com.iti.bmcopilot.knowledge.pipeline;

import com.iti.bmcopilot.copilot.PromptInjectionDetector;
import com.iti.bmcopilot.retrieval.VectorFormat;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Stage 5: write chunks, embeddings and metadata to PostgreSQL (pgvector column + generated
 * tsvector column for keyword search). All SQL is parameterised. Chunks containing
 * instruction-like text are flagged as suspicious at index time.
 */
@Component
public class ChunkIndexer {
    private final JdbcTemplate jdbc;
    private final PromptInjectionDetector injectionDetector;

    public ChunkIndexer(JdbcTemplate jdbc, PromptInjectionDetector injectionDetector) {
        this.jdbc = jdbc;
        this.injectionDetector = injectionDetector;
    }

    /** @return number of chunks flagged as suspicious */
    public int index(long documentId, List<TextChunk> chunks, List<float[]> vectors) {
        if (chunks.size() != vectors.size()) {
            throw new IllegalArgumentException("chunks and vectors differ in size");
        }
        List<Object[]> rows = new ArrayList<>();
        int suspicious = 0;
        for (int i = 0; i < chunks.size(); i++) {
            TextChunk c = chunks.get(i);
            boolean flag = injectionDetector.isSuspicious(c.text());
            if (flag) {
                suspicious++;
            }
            rows.add(new Object[]{documentId, c.index(), c.pageNumber(), truncate(c.section()), c.text(),
                    VectorFormat.toLiteral(vectors.get(i)), flag});
        }
        jdbc.batchUpdate("""
                INSERT INTO document_chunks (document_id, chunk_index, page_number, section, content, embedding, suspicious)
                VALUES (?, ?, ?, ?, ?, ?::vector, ?)""", rows);
        return suspicious;
    }

    private static String truncate(String s) {
        return s == null || s.length() <= 255 ? s : s.substring(0, 255);
    }
}
