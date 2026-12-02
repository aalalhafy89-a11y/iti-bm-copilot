package com.iti.bmcopilot.copilot.agent;

import org.springframework.stereotype.Component;

/**
 * Test hook for the evaluation suite: makes a named agent step fail or hang so the orchestrator's
 * timeout and fallback behaviour can be demonstrated. Not exposed through any endpoint.
 */
@Component
public class FaultInjector {
    public enum Mode { NONE, FAIL, HANG }

    private volatile String agent;
    private volatile Mode mode = Mode.NONE;

    public void inject(String agentName, Mode mode) {
        this.agent = agentName;
        this.mode = mode;
    }

    public void clear() {
        this.agent = null;
        this.mode = Mode.NONE;
    }

    public void check(String agentName) {
        if (mode == Mode.NONE || !agentName.equals(agent)) {
            return;
        }
        if (mode == Mode.FAIL) {
            throw new IllegalStateException("Injected failure in " + agentName);
        }
        try {
            Thread.sleep(Long.MAX_VALUE);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Injected hang in " + agentName + " interrupted");
        }
    }
}
