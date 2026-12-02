package com.iti.bmcopilot.audit;

import java.math.BigDecimal;

public record AiUsageSummary(String component, String model, Long calls, Long promptTokens, Long completionTokens,
                             BigDecimal estimatedCostUsd) {
}
