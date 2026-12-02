package com.iti.bmcopilot.retrieval;

import com.iti.bmcopilot.ai.EmbeddingGateway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Hybrid retrieval: semantic (pgvector) + keyword (PostgreSQL full text), combined with
 * Reciprocal Rank Fusion:
 *
 * <pre>  score(chunk) = sum over channels c of 1 / (k + rank_c(chunk))     with k = 60 by default</pre>
 *
 * RRF only uses ranks, so the two channels' raw scores (cosine similarity vs ts_rank) do not need
 * to be calibrated against each other. A chunk found by both channels outranks one found by only one.
 * Ties are broken by semantic similarity, then chunk id, so results are deterministic.
 */
@Service
public class HybridRetriever {
    private static final Logger log = LoggerFactory.getLogger(HybridRetriever.class);

    private final ChunkSearchRepository search;
    private final EmbeddingGateway embeddings;
    private final RetrievalProperties props;

    public HybridRetriever(ChunkSearchRepository search, EmbeddingGateway embeddings, RetrievalProperties props) {
        this.search = search;
        this.embeddings = embeddings;
        this.props = props;
    }

    public List<RetrievedPassage> retrieve(String query) {
        return retrieve(query, props.topK());
    }

    public List<RetrievedPassage> retrieve(String query, int topK) {
        List<ChunkSearchRepository.Hit> semantic = search.semantic(embeddings.embed(query), props.candidatePool());
        List<ChunkSearchRepository.Hit> keyword = search.keyword(keywordTerms(query), props.candidatePool());
        return fuse(semantic, keyword, topK);
    }

    /** Keyword-only retrieval, used by the retrieval agent when a reformulated query is tried. */
    public List<RetrievedPassage> retrieveKeywordOnly(Set<String> terms, int topK) {
        return fuse(List.of(), search.keyword(terms, props.candidatePool()), topK);
    }

    List<RetrievedPassage> fuse(List<ChunkSearchRepository.Hit> semantic, List<ChunkSearchRepository.Hit> keyword, int topK) {
        Map<Long, Double> fused = new HashMap<>();
        Map<Long, Integer> semRank = new HashMap<>();
        Map<Long, Integer> kwRank = new HashMap<>();
        Map<Long, Double> similarity = new HashMap<>();
        for (int i = 0; i < semantic.size(); i++) {
            long id = semantic.get(i).chunkId();
            semRank.put(id, i + 1);
            similarity.put(id, semantic.get(i).score());
            fused.merge(id, 1.0 / (props.rrfK() + i + 1), Double::sum);
        }
        for (int i = 0; i < keyword.size(); i++) {
            long id = keyword.get(i).chunkId();
            kwRank.put(id, i + 1);
            fused.merge(id, 1.0 / (props.rrfK() + i + 1), Double::sum);
        }
        List<Long> ordered = fused.keySet().stream()
                .sorted(Comparator.comparingDouble((Long id) -> -fused.get(id))
                        .thenComparingDouble(id -> -similarity.getOrDefault(id, 0.0))
                        .thenComparingLong(id -> id))
                .limit(topK)
                .toList();
        Map<Long, RetrievedPassage> loaded = search.load(ordered);
        List<RetrievedPassage> result = new ArrayList<>();
        for (Long id : ordered) {
            RetrievedPassage p = loaded.get(id);
            if (p != null) {
                result.add(p.withFusion(similarity.getOrDefault(id, 0.0), semRank.getOrDefault(id, 0),
                        kwRank.getOrDefault(id, 0), fused.get(id)));
            }
        }
        log.debug("hybrid_retrieval semantic={} keyword={} fused={}", semantic.size(), keyword.size(), result.size());
        return result;
    }

    static Set<String> keywordTerms(String query) {
        Set<String> terms = new LinkedHashSet<>();
        for (String raw : TextTerms.normalize(query).split("[^\\p{L}\\p{N}]+")) {
            if (raw.length() > 1 && !TextTerms.terms(raw).isEmpty()) {
                terms.add(raw);
            }
        }
        return terms;
    }
}
