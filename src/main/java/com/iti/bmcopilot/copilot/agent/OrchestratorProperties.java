package com.iti.bmcopilot.copilot.agent;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "copilot.orchestrator")
public record OrchestratorProperties(int maxIterations, long stepTimeoutMs, long totalTimeoutMs) {
}
