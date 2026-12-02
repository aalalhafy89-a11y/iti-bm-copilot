package com.iti.bmcopilot.ai;

import com.iti.bmcopilot.audit.AiUsageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Wraps every chat call with structured logging and a persisted token/cost record. */
@Component
public class MeteredLlm {
    private static final Logger log = LoggerFactory.getLogger(MeteredLlm.class);
    private final LlmGateway gateway;
    private final AiUsageService usage;

    public MeteredLlm(LlmGateway gateway, AiUsageService usage) {
        this.gateway = gateway;
        this.usage = usage;
    }

    public LlmResult chat(LlmCall call) {
        long start = System.nanoTime();
        try {
            LlmResult result = gateway.chat(call);
            usage.record(call.runId(), call.username(), call.component(), result.model(),
                    result.promptTokens(), result.completionTokens(), result.latencyMs(), true);
            log.info("llm_call component={} purpose={} model={} promptTokens={} completionTokens={} latencyMs={}",
                    call.component(), call.purpose(), result.model(), result.promptTokens(),
                    result.completionTokens(), result.latencyMs());
            return result;
        } catch (RuntimeException e) {
            long latency = (System.nanoTime() - start) / 1_000_000;
            usage.record(call.runId(), call.username(), call.component(), gateway.modelName(), 0, 0, latency, false);
            log.warn("llm_call_failed component={} purpose={} error={}", call.component(), call.purpose(), e.toString());
            throw e;
        }
    }

    public boolean isOffline() {
        return gateway instanceof OfflineLlmGateway;
    }
}
