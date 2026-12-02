package com.iti.bmcopilot.copilot.agent;

import java.util.Set;

/**
 * A specialised agent with a single responsibility, a restricted tool set and a termination condition.
 *
 * @param <I> typed input message
 * @param <O> typed output message
 */
public interface Agent<I, O> {
    String name();

    Set<AgentTool> allowedTools();

    /** Human-readable termination condition, reported in the architecture docs and agent trace. */
    String terminationCondition();

    O run(I input, AgentContext context);
}
