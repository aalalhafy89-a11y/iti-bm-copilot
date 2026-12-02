package com.iti.bmcopilot.ai;

/**
 * A typed request to a chat model.
 *
 * @param runId        correlation id used for usage records
 * @param username     user on whose behalf the call is made
 * @param component    calling component (agent or service) for the usage report
 * @param purpose      the step being performed
 * @param systemPrompt trusted instructions
 * @param userPrompt   question plus delimited, untrusted source text
 * @param offlineHint  structured context used only by the deterministic offline gateway
 */
public record LlmCall(String runId, String username, String component, LlmPurpose purpose,
                      String systemPrompt, String userPrompt, Object offlineHint) {
}
