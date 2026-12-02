package com.iti.bmcopilot.common;

import org.slf4j.MDC;

import java.util.UUID;

/** Holds the correlation (run) id of the current request in the logging MDC. */
public final class RunContext {
    public static final String MDC_KEY = "runId";
    public static final String HEADER = "X-Run-Id";

    private RunContext() {
    }

    public static String currentRunId() {
        String id = MDC.get(MDC_KEY);
        return id != null ? id : "no-run";
    }

    public static String newRunId() {
        return UUID.randomUUID().toString();
    }

    /** Runs a task with the given run id in the MDC (for worker threads). */
    public static <T> T withRunId(String runId, java.util.function.Supplier<T> task) {
        String previous = MDC.get(MDC_KEY);
        MDC.put(MDC_KEY, runId);
        try {
            return task.get();
        } finally {
            if (previous == null) {
                MDC.remove(MDC_KEY);
            } else {
                MDC.put(MDC_KEY, previous);
            }
        }
    }
}
