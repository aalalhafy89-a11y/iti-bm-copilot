package com.iti.bmcopilot.copilot.agent;

/**
 * Tools an agent may be granted. There is deliberately no tool that creates, submits,
 * approves or executes a service request: agents cannot bypass the supervisor approval gate.
 */
public enum AgentTool {
    HYBRID_SEARCH,
    KEYWORD_SEARCH,
    LLM_REVIEW,
    REQUEST_CATALOG
}
