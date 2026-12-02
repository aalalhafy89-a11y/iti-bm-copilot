package com.iti.bmcopilot.copilot.agent;

import com.iti.bmcopilot.copilot.agent.AgentMessages.RetrievalResult;
import com.iti.bmcopilot.copilot.agent.AgentMessages.RetrievalTask;
import com.iti.bmcopilot.retrieval.EvidenceAssessment;
import com.iti.bmcopilot.retrieval.EvidenceAssessor;
import com.iti.bmcopilot.retrieval.RetrievedPassage;
import com.iti.bmcopilot.retrieval.TextTerms;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Finds passages and judges evidence strength.
 * Iteration 1: hybrid search on the question. If evidence is insufficient and the iteration limit
 * allows, iteration 2 runs a keyword search on the question's salient terms and merges the results.
 */
@Component
public class KnowledgeRetrievalAgent implements Agent<RetrievalTask, RetrievalResult> {
    private final ToolBox tools;
    private final EvidenceAssessor assessor;

    public KnowledgeRetrievalAgent(ToolBox tools, EvidenceAssessor assessor) {
        this.tools = tools;
        this.assessor = assessor;
    }

    @Override
    public String name() {
        return "KnowledgeRetrievalAgent";
    }

    @Override
    public Set<AgentTool> allowedTools() {
        return Set.of(AgentTool.HYBRID_SEARCH, AgentTool.KEYWORD_SEARCH);
    }

    @Override
    public String terminationCondition() {
        return "Stops when evidence is sufficient or when the iteration limit is reached";
    }

    @Override
    public RetrievalResult run(RetrievalTask task, AgentContext ctx) {
        List<String> queries = new ArrayList<>();
        queries.add(task.question());
        List<RetrievedPassage> passages = tools.hybridSearch(this, task.question(), task.topK());
        EvidenceAssessment evidence = assessor.assess(task.question(), passages);
        int iteration = 1;
        if (evidence.sufficient()) {
            return new RetrievalResult(passages, evidence, iteration, queries, "sufficient evidence");
        }
        while (iteration < ctx.maxIterations()) {
            iteration++;
            Set<String> terms = TextTerms.salientTerms(task.question());
            if (terms.isEmpty()) {
                break;
            }
            queries.add("keywords: " + String.join(" ", terms));
            List<RetrievedPassage> more = tools.keywordSearch(this, terms, task.topK());
            passages = merge(passages, more, task.topK());
            evidence = assessor.assess(task.question(), passages);
            if (evidence.sufficient()) {
                return new RetrievalResult(passages, evidence, iteration, queries, "sufficient evidence after reformulation");
            }
        }
        return new RetrievalResult(passages, evidence, iteration, queries, "iteration limit reached: " + evidence.reason());
    }

    private static List<RetrievedPassage> merge(List<RetrievedPassage> a, List<RetrievedPassage> b, int topK) {
        Map<Long, RetrievedPassage> map = new LinkedHashMap<>();
        a.forEach(p -> map.put(p.chunkId(), p));
        b.forEach(p -> map.putIfAbsent(p.chunkId(), p));
        return map.values().stream()
                .sorted(Comparator.comparingDouble(RetrievedPassage::fusedScore).reversed())
                .limit(topK)
                .toList();
    }
}
