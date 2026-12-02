package com.iti.bmcopilot.audit;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.math.BigDecimal;
import java.util.List;

public interface AiUsageRepository extends JpaRepository<AiUsageRecord, Long> {
    List<AiUsageRecord> findByRunIdOrderByIdAsc(String runId);

    List<AiUsageRecord> findTop200ByOrderByIdDesc();

    @Query("select coalesce(sum(a.totalTokens), 0) from AiUsageRecord a where a.runId = :runId")
    long sumTokensByRunId(String runId);

    @Query("select coalesce(sum(a.estimatedCostUsd), 0) from AiUsageRecord a where a.runId = :runId")
    BigDecimal sumCostByRunId(String runId);

    @Query("""
            select new com.iti.bmcopilot.audit.AiUsageSummary(
                a.component, a.model, count(a), sum(a.promptTokens), sum(a.completionTokens), sum(a.estimatedCostUsd))
            from AiUsageRecord a group by a.component, a.model order by a.component""")
    List<AiUsageSummary> summarizeByComponent();
}
