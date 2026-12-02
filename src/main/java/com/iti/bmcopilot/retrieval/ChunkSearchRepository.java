package com.iti.bmcopilot.retrieval;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Parameterised SQL for the two retrieval channels: pgvector cosine search and PostgreSQL full-text search. */
@Repository
public class ChunkSearchRepository {
    private final NamedParameterJdbcTemplate jdbc;

    public ChunkSearchRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Hit(long chunkId, double score) {
    }

    /** Nearest chunks by cosine distance; score = cosine similarity. */
    public List<Hit> semantic(float[] queryVector, int limit) {
        var params = new MapSqlParameterSource()
                .addValue("q", VectorFormat.toLiteral(queryVector))
                .addValue("limit", limit);
        return jdbc.query("""
                SELECT id, 1 - (embedding <=> CAST(:q AS vector)) AS similarity
                FROM document_chunks
                ORDER BY embedding <=> CAST(:q AS vector)
                LIMIT :limit""", params, (rs, i) -> new Hit(rs.getLong("id"), rs.getDouble("similarity")));
    }

    /**
     * Full-text search. Terms are OR-ed (any term may match). Results are ordered first by how many
     * distinct query terms a chunk contains (coverage), then by ts_rank_cd. Ordering by coverage first
     * stops very frequent words (e.g. "card") from drowning out the specific terms of the question.
     * Every term is bound as a parameter; no user text is concatenated into SQL.
     */
    public List<Hit> keyword(Set<String> rawTerms, int limit) {
        List<String> terms = rawTerms.stream()
                .map(t -> t.replaceAll("[^\\p{L}\\p{N}]", ""))
                .filter(t -> t.length() > 1)
                .distinct()
                .limit(16)
                .toList();
        if (terms.isEmpty()) {
            return List.of();
        }
        var params = new MapSqlParameterSource()
                .addValue("q", String.join(" | ", terms))
                .addValue("limit", limit);
        StringBuilder coverage = new StringBuilder();
        for (int i = 0; i < terms.size(); i++) {
            params.addValue("t" + i, terms.get(i));
            if (i > 0) {
                coverage.append(" + ");
            }
            coverage.append("(CASE WHEN content_tsv @@ plainto_tsquery('english', :t").append(i).append(") THEN 1 ELSE 0 END)");
        }
        String sql = "SELECT id, " + coverage + " AS matched, ts_rank_cd(content_tsv, to_tsquery('english', :q), 32) AS rank "
                + "FROM document_chunks WHERE content_tsv @@ to_tsquery('english', :q) "
                + "ORDER BY matched DESC, rank DESC, id LIMIT :limit";
        return jdbc.query(sql, params, (rs, i) -> new Hit(rs.getLong("id"), rs.getInt("matched") + rs.getDouble("rank")));
    }

    public Map<Long, RetrievedPassage> load(Collection<Long> chunkIds) {
        if (chunkIds.isEmpty()) {
            return Map.of();
        }
        var params = new MapSqlParameterSource().addValue("ids", chunkIds);
        Map<Long, RetrievedPassage> result = new LinkedHashMap<>();
        jdbc.query("""
                SELECT c.id, c.document_id, d.title, d.source_filename, d.doc_version, c.page_number, c.section,
                       c.content, c.suspicious
                FROM document_chunks c JOIN documents d ON d.id = c.document_id
                WHERE c.id IN (:ids)""", params, rs -> {
            Integer page = rs.getObject("page_number") == null ? null : rs.getInt("page_number");
            result.put(rs.getLong("id"), new RetrievedPassage(rs.getLong("id"), rs.getLong("document_id"),
                    rs.getString("title"), rs.getString("source_filename"), rs.getString("doc_version"), page,
                    rs.getString("section"), rs.getString("content"), rs.getBoolean("suspicious"), 0, 0, 0, 0));
        });
        return result;
    }

    public long countChunks() {
        Long n = jdbc.getJdbcTemplate().queryForObject("SELECT count(*) FROM document_chunks", Long.class);
        return n == null ? 0 : n;
    }
}
