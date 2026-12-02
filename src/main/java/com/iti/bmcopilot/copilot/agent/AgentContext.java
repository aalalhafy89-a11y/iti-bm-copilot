package com.iti.bmcopilot.copilot.agent;

/** Run-scoped context handed to every agent. */
public record AgentContext(String runId, String username, int maxIterations) {
}
