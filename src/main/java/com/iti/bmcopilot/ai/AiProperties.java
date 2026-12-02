package com.iti.bmcopilot.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "copilot.ai")
public record AiProperties(String provider, int embeddingDimensions) {
    public boolean offline() {
        return provider == null || provider.isBlank() || "offline".equalsIgnoreCase(provider);
    }
}
