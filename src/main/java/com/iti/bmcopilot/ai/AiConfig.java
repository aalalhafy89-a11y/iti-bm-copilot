package com.iti.bmcopilot.ai;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * Chooses the AI implementation from {@code copilot.ai.provider}:
 * <ul>
 *   <li>{@code offline} - deterministic hashing embeddings and an extractive answer generator (no network).</li>
 *   <li>{@code ollama} / {@code openai} - real models through Spring AI.</li>
 * </ul>
 */
@Configuration
public class AiConfig {
    private static final Logger log = LoggerFactory.getLogger(AiConfig.class);

    @Bean
    LlmGateway llmGateway(AiProperties props, ObjectProvider<ChatModel> chatModel, Environment env) {
        if (props.offline()) {
            log.info("AI provider: offline (deterministic extractive answers)");
            return new OfflineLlmGateway();
        }
        ChatModel model = chatModel.getIfAvailable();
        if (model == null) {
            throw new IllegalStateException("copilot.ai.provider=" + props.provider()
                    + " but no Spring AI ChatModel is configured. Set SPRING_AI_CHAT=" + props.provider());
        }
        String name = "ollama".equalsIgnoreCase(props.provider())
                ? env.getProperty("spring.ai.ollama.chat.options.model", "ollama")
                : env.getProperty("spring.ai.openai.chat.options.model", "openai");
        log.info("AI provider: {} chat model {}", props.provider(), name);
        return new SpringAiLlmGateway(model, name);
    }

    @Bean
    EmbeddingGateway embeddingGateway(AiProperties props, ObjectProvider<EmbeddingModel> embeddingModel, Environment env) {
        if (props.offline()) {
            return new HashingEmbeddingGateway(props.embeddingDimensions());
        }
        EmbeddingModel model = embeddingModel.getIfAvailable();
        if (model == null) {
            throw new IllegalStateException("copilot.ai.provider=" + props.provider()
                    + " but no Spring AI EmbeddingModel is configured. Set SPRING_AI_EMBEDDING=" + props.provider());
        }
        String name = "ollama".equalsIgnoreCase(props.provider())
                ? env.getProperty("spring.ai.ollama.embedding.options.model", "ollama-embedding")
                : env.getProperty("spring.ai.openai.embedding.options.model", "openai-embedding");
        return new SpringAiEmbeddingGateway(model, props.embeddingDimensions(), name);
    }
}
