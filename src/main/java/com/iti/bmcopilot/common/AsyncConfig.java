package com.iti.bmcopilot.common;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Configuration
public class AsyncConfig {
    /** Executor used by the orchestrator to run agent steps with per-step timeouts. */
    @Bean(destroyMethod = "shutdownNow")
    public ExecutorService agentExecutor() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }
}
