package com.iti.bmcopilot.ai;

/** Chat model abstraction. Implementations: Spring AI (Ollama/OpenAI) or deterministic offline. */
public interface LlmGateway {
    LlmResult chat(LlmCall call);

    String modelName();
}
