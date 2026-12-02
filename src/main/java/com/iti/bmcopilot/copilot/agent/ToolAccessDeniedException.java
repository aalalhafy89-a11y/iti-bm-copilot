package com.iti.bmcopilot.copilot.agent;

public class ToolAccessDeniedException extends RuntimeException {
    public ToolAccessDeniedException(String agent, AgentTool tool) {
        super("Agent " + agent + " is not allowed to use tool " + tool);
    }
}
