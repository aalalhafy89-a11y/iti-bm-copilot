package com.iti.bmcopilot.copilot;

import com.iti.bmcopilot.ai.LlmCall;
import com.iti.bmcopilot.ai.LlmPurpose;
import com.iti.bmcopilot.ai.LlmResult;
import com.iti.bmcopilot.ai.MeteredLlm;
import org.springframework.stereotype.Component;

import java.util.List;

/** Generates a grounded draft answer from numbered sources (shared by orchestrated and fallback paths). */
@Component
public class AnswerComposer {
    private final MeteredLlm llm;
    private final PromptBuilder prompts;
    private final AnswerParser parser;

    public AnswerComposer(MeteredLlm llm, PromptBuilder prompts, AnswerParser parser) {
        this.llm = llm;
        this.prompts = prompts;
        this.parser = parser;
    }

    public DraftAnswer compose(String runId, String username, String component, String question, SourceSet sources,
                               List<String> correctionNotes) {
        if (sources.isEmpty()) {
            return new DraftAnswer("", List.of(), true, List.of());
        }
        LlmResult result = llm.chat(new LlmCall(runId, username, component, LlmPurpose.ANSWER,
                PromptBuilder.ANSWER_SYSTEM_PROMPT, prompts.answerUserPrompt(question, sources, correctionNotes),
                prompts.offlineHint(question, sources)));
        return parser.parse(result.text(), sources);
    }
}
