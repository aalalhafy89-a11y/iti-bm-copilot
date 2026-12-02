package com.iti.bmcopilot.ai;

import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;

import java.util.List;

/** Calls a real chat model (Ollama or OpenAI) through Spring AI. */
public class SpringAiLlmGateway implements LlmGateway {
    private final ChatModel chatModel;
    private final String configuredModel;

    public SpringAiLlmGateway(ChatModel chatModel, String configuredModel) {
        this.chatModel = chatModel;
        this.configuredModel = configuredModel;
    }

    @Override
    public LlmResult chat(LlmCall call) {
        long start = System.nanoTime();
        Prompt prompt = new Prompt(List.of(new SystemMessage(call.systemPrompt()), new UserMessage(call.userPrompt())));
        ChatResponse response = chatModel.call(prompt);
        long latency = (System.nanoTime() - start) / 1_000_000;
        String text = response.getResult() != null && response.getResult().getOutput() != null
                ? response.getResult().getOutput().getText() : "";
        Usage usage = response.getMetadata() != null ? response.getMetadata().getUsage() : null;
        int promptTokens = usage != null && usage.getPromptTokens() != null ? usage.getPromptTokens() : estimate(call.systemPrompt() + call.userPrompt());
        int completionTokens = usage != null && usage.getCompletionTokens() != null ? usage.getCompletionTokens() : estimate(text);
        String model = response.getMetadata() != null && response.getMetadata().getModel() != null
                && !response.getMetadata().getModel().isBlank() ? response.getMetadata().getModel() : configuredModel;
        return new LlmResult(text == null ? "" : text, model, promptTokens, completionTokens, latency);
    }

    @Override
    public String modelName() {
        return configuredModel;
    }

    static int estimate(String text) {
        return text == null ? 0 : Math.max(1, (int) Math.ceil(text.length() / 4.0));
    }
}
