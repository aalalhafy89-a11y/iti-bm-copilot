package com.iti.bmcopilot.ai;

public record LlmResult(String text, String model, int promptTokens, int completionTokens, long latencyMs) {
}
