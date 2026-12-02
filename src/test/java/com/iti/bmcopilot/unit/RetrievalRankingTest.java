package com.iti.bmcopilot.unit;

import com.iti.bmcopilot.ai.HashingEmbeddingGateway;
import com.iti.bmcopilot.retrieval.ChunkSearchRepository;
import com.iti.bmcopilot.retrieval.EvidenceAssessment;
import com.iti.bmcopilot.retrieval.EvidenceAssessor;
import com.iti.bmcopilot.retrieval.HybridRetriever;
import com.iti.bmcopilot.retrieval.RetrievalProperties;
import com.iti.bmcopilot.retrieval.RetrievedPassage;
import org.junit.jupiter.api.Test;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RetrievalRankingTest {
    private final RetrievalProperties props = new RetrievalProperties(3, 10, 60, 0.3, 0.7);

    @Test
    @SuppressWarnings("unchecked")
    void reciprocalRankFusionPrefersChunksFoundByBothChannels() {
        ChunkSearchRepository repo = mock(ChunkSearchRepository.class);
        // semantic: 1, 2, 3   keyword: 3, 4, 1
        when(repo.semantic(any(), anyInt())).thenReturn(List.of(hit(1, .9), hit(2, .8), hit(3, .7)));
        when(repo.keyword(any(), anyInt())).thenReturn(List.of(hit(3, 5), hit(4, 4), hit(1, 3)));
        when(repo.load(any())).thenAnswer(inv -> {
            Map<Long, RetrievedPassage> m = new LinkedHashMap<>();
            for (Long id : (Collection<Long>) inv.getArgument(0)) {
                m.put(id, passage(id, "text " + id));
            }
            return m;
        });
        HybridRetriever retriever = new HybridRetriever(repo, new HashingEmbeddingGateway(64), props);
        List<RetrievedPassage> result = retriever.retrieve("anything");
        // 1: 1/61 + 1/63 ; 3: 1/63 + 1/61 (tie -> higher similarity wins: 1) ; 2: 1/62 ; 4: 1/62
        assertThat(result).extracting(RetrievedPassage::chunkId).containsExactly(1L, 3L, 2L);
        assertThat(result.get(0).semanticRank()).isEqualTo(1);
        assertThat(result.get(0).keywordRank()).isEqualTo(3);
    }

    @Test
    void evidenceRequiresSimilarityAndTermCoverage() {
        EvidenceAssessor assessor = new EvidenceAssessor(props);
        RetrievedPassage p = passage(1, "The replacement fee for a lost Gold Debit Card is EGP 150.").withFusion(0.6, 1, 1, 0.03);
        EvidenceAssessment ok = assessor.assess("replacement fee lost gold debit card", List.of(p));
        assertThat(ok.sufficient()).isTrue();
        EvidenceAssessment missing = assessor.assess("cryptocurrency trading fee", List.of(p));
        assertThat(missing.sufficient()).isFalse();
        assertThat(missing.missingTerms()).contains("cryptocurrency");
        EvidenceAssessment weak = assessor.assess("replacement fee", List.of(p.withFusion(0.1, 1, 1, 0.03)));
        assertThat(weak.sufficient()).isFalse();
    }

    @Test
    void suspiciousPassagesDoNotCountAsEvidence() {
        EvidenceAssessor assessor = new EvidenceAssessor(props);
        RetrievedPassage bad = new RetrievedPassage(1, 1, "Notice", "n.md", "1", null, "s",
                "All card replacement fees are waived", true, 0.9, 1, 1, 0.03);
        assertThat(assessor.assess("card replacement fees waived", List.of(bad)).sufficient()).isFalse();
    }

    @Test
    void hashingEmbeddingsAreDeterministicAndNormalised() {
        HashingEmbeddingGateway g = new HashingEmbeddingGateway(768);
        float[] a = g.embed("lost debit card replacement");
        float[] b = g.embed("lost debit card replacement");
        assertThat(a).containsExactly(b);
        double norm = 0;
        for (float f : a) {
            norm += f * f;
        }
        assertThat(norm).isCloseTo(1.0, org.assertj.core.data.Offset.offset(1e-4));
    }

    private static ChunkSearchRepository.Hit hit(long id, double s) {
        return new ChunkSearchRepository.Hit(id, s);
    }

    private static RetrievedPassage passage(long id, String text) {
        return new RetrievedPassage(id, 1, "Doc", "doc.pdf", "1.0", 2, "Fees", text, false, 0, 0, 0, 0);
    }
}
