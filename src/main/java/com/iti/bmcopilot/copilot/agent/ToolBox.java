package com.iti.bmcopilot.copilot.agent;

import com.iti.bmcopilot.ai.LlmCall;
import com.iti.bmcopilot.ai.LlmResult;
import com.iti.bmcopilot.ai.MeteredLlm;
import com.iti.bmcopilot.retrieval.HybridRetriever;
import com.iti.bmcopilot.retrieval.RetrievedPassage;
import com.iti.bmcopilot.servicerequest.RequestCategory;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * The only way agents reach external capabilities. Each call names the calling agent and is
 * checked against that agent's {@link Agent#allowedTools()}; a call outside the allowed set throws.
 */
@Component
public class ToolBox {
    private final HybridRetriever retriever;
    private final MeteredLlm llm;

    public ToolBox(HybridRetriever retriever, MeteredLlm llm) {
        this.retriever = retriever;
        this.llm = llm;
    }

    public List<RetrievedPassage> hybridSearch(Agent<?, ?> caller, String query, int topK) {
        require(caller, AgentTool.HYBRID_SEARCH);
        return retriever.retrieve(query, topK);
    }

    public List<RetrievedPassage> keywordSearch(Agent<?, ?> caller, Set<String> terms, int topK) {
        require(caller, AgentTool.KEYWORD_SEARCH);
        return retriever.retrieveKeywordOnly(terms, topK);
    }

    public LlmResult review(Agent<?, ?> caller, LlmCall call) {
        require(caller, AgentTool.LLM_REVIEW);
        return llm.chat(call);
    }

    public List<RequestCategory> requestCatalog(Agent<?, ?> caller) {
        require(caller, AgentTool.REQUEST_CATALOG);
        return Arrays.asList(RequestCategory.values());
    }

    public boolean modelIsOffline() {
        return llm.isOffline();
    }

    private static void require(Agent<?, ?> caller, AgentTool tool) {
        if (!caller.allowedTools().contains(tool)) {
            throw new ToolAccessDeniedException(caller.name(), tool);
        }
    }
}
