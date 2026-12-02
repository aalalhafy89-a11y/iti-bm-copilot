package com.iti.bmcopilot.audit;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Stores token usage and estimated cost for every model call so it can be queried per run. */
@Service
public class AiUsageService {
    private final AiUsageRepository repository;
    private final BigDecimal promptPricePer1k;
    private final BigDecimal completionPricePer1k;

    public AiUsageService(AiUsageRepository repository,
                          @Value("${copilot.ai.price-per-1k-prompt-tokens}") BigDecimal promptPricePer1k,
                          @Value("${copilot.ai.price-per-1k-completion-tokens}") BigDecimal completionPricePer1k) {
        this.repository = repository;
        this.promptPricePer1k = promptPricePer1k;
        this.completionPricePer1k = completionPricePer1k;
    }

    public BigDecimal estimateCost(int promptTokens, int completionTokens) {
        BigDecimal cost = promptPricePer1k.multiply(BigDecimal.valueOf(promptTokens))
                .add(completionPricePer1k.multiply(BigDecimal.valueOf(completionTokens)))
                .divide(BigDecimal.valueOf(1000), 6, RoundingMode.HALF_UP);
        return cost;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public AiUsageRecord record(String runId, String username, String component, String model,
                                int promptTokens, int completionTokens, long latencyMs, boolean success) {
        return repository.save(new AiUsageRecord(runId, username, component, model, promptTokens, completionTokens,
                estimateCost(promptTokens, completionTokens), latencyMs, success));
    }
}
