package com.iti.bmcopilot.knowledge;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "copilot.knowledge")
public record KnowledgeProperties(String corpusDir, boolean ingestOnStartup, int chunkSizeWords, int chunkOverlapWords) {
}
