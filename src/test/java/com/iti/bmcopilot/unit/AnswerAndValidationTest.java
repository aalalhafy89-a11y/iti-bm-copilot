package com.iti.bmcopilot.unit;

import com.iti.bmcopilot.ai.LlmGateway;
import com.iti.bmcopilot.ai.MeteredLlm;
import com.iti.bmcopilot.ai.OfflineAnswerHint;
import com.iti.bmcopilot.ai.OfflineLlmGateway;
import com.iti.bmcopilot.audit.AiUsageService;
import com.iti.bmcopilot.copilot.AnswerParser;
import com.iti.bmcopilot.copilot.DraftAnswer;
import com.iti.bmcopilot.copilot.PromptBuilder;
import com.iti.bmcopilot.copilot.PromptInjectionDetector;
import com.iti.bmcopilot.copilot.SourceSet;
import com.iti.bmcopilot.copilot.agent.AgentContext;
import com.iti.bmcopilot.copilot.agent.AgentMessages;
import com.iti.bmcopilot.copilot.agent.AgentMessages.ValidationPhase;
import com.iti.bmcopilot.copilot.agent.AgentMessages.Verdict;
import com.iti.bmcopilot.copilot.agent.KnowledgeRetrievalAgent;
import com.iti.bmcopilot.copilot.agent.PolicyValidationAgent;
import com.iti.bmcopilot.copilot.agent.ToolAccessDeniedException;
import com.iti.bmcopilot.copilot.agent.ToolBox;
import com.iti.bmcopilot.retrieval.EvidenceAssessment;
import com.iti.bmcopilot.retrieval.HybridRetriever;
import com.iti.bmcopilot.retrieval.RetrievedPassage;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class AnswerAndValidationTest {

    private final RetrievedPassage gold = new RetrievedPassage(1, 1, "Debit Card Guide", "debit-cards-guide.pdf", "3.2", 5,
            "4. Replacement Fees", "Replacement of a lost or stolen Gold Debit Card: EGP 150.", false, 0.7, 1, 1, 0.03);
    private final RetrievedPassage classic = new RetrievedPassage(2, 1, "Debit Card Guide", "debit-cards-guide.pdf", "3.2", 4,
            "3. Issuance and Annual Fees", "Classic Debit Card: issuance fee EGP 75; annual fee EGP 50.", false, 0.5, 2, 2, 0.02);
    private final SourceSet sources = SourceSet.of(List.of(gold, classic));
    private final AnswerParser parser = new AnswerParser();

    @Test
    void parsesJsonAndMapsCitationsToDocumentAndPage() {
        DraftAnswer d = parser.parse("Sure! ```json\n{\"answer\":\"The fee is EGP 150 [S1].\",\"citations\":[\"S1\"],\"insufficient\":false}\n```", sources);
        assertThat(d.grounded()).isTrue();
        assertThat(d.citations().get(0).sourceFilename()).isEqualTo("debit-cards-guide.pdf");
        assertThat(d.citations().get(0).pageNumber()).isEqualTo(5);
    }

    @Test
    void citationsToUnknownSourcesAreInvalid() {
        DraftAnswer d = parser.parse("{\"answer\":\"The fee is EGP 150 [S9].\",\"citations\":[\"S9\"],\"insufficient\":false}", sources);
        assertThat(d.grounded()).isFalse();
        assertThat(d.invalidCitations()).containsExactly("S9");
    }

    @Test
    void offlineGeneratorExtractsAndCitesTheMatchingSentence() {
        String out = new OfflineLlmGateway().chat(new com.iti.bmcopilot.ai.LlmCall("r", "u", "c",
                com.iti.bmcopilot.ai.LlmPurpose.ANSWER, "s", "p",
                new OfflineAnswerHint("replacement fee for a lost gold debit card",
                        List.of(new OfflineAnswerHint.Source("S1", gold.content(), gold.documentTitle(), gold.section()),
                                new OfflineAnswerHint.Source("S2", classic.content(), classic.documentTitle(), classic.section()))))).text();
        DraftAnswer d = parser.parse(out, sources);
        assertThat(d.text()).contains("EGP 150");
        assertThat(d.citations()).extracting(c -> c.sourceId()).contains("S1");
    }

    @Test
    void policyAgentFlagsFiguresNotInCitedSources() {
        PolicyValidationAgent agent = new PolicyValidationAgent(toolBox(), new PromptBuilder(new PromptInjectionDetector()));
        DraftAnswer invented = parser.parse("{\"answer\":\"The fee is EGP 99 [S1].\",\"citations\":[\"S1\"]}", sources);
        var retrieval = new AgentMessages.RetrievalResult(List.of(gold, classic),
                new EvidenceAssessment(true, 0.7, 1, Set.of(), "ok"), 1, List.of("q"), "ok");
        var result = agent.run(new AgentMessages.ValidationTask(ValidationPhase.POST_ANSWER, "fee?", retrieval, invented),
                new AgentContext("r", "u", 2));
        assertThat(result.verdict()).isEqualTo(Verdict.UNSUPPORTED_CLAIMS);
        assertThat(result.unsupportedClaims()).anyMatch(s -> s.contains("99"));

        DraftAnswer faithful = parser.parse("{\"answer\":\"The fee is EGP 150 [S1].\",\"citations\":[\"S1\"]}", sources);
        assertThat(agent.run(new AgentMessages.ValidationTask(ValidationPhase.POST_ANSWER, "fee?", retrieval, faithful),
                new AgentContext("r", "u", 2)).verdict()).isEqualTo(Verdict.SUPPORTED);
    }

    @Test
    void policyAgentDetectsAmbiguousProductQuestions() {
        RetrievedPassage credit = new RetrievedPassage(3, 2, "Credit Card Guide", "credit.pdf", "1", 5, "Fees",
                "Gold Credit Card: annual fee EGP 600.", false, 0.6, 3, 3, 0.01);
        PolicyValidationAgent agent = new PolicyValidationAgent(toolBox(), new PromptBuilder(new PromptInjectionDetector()));
        var retrieval = new AgentMessages.RetrievalResult(List.of(classic, credit),
                new EvidenceAssessment(true, 0.6, 1, Set.of(), "ok"), 1, List.of("q"), "ok");
        var result = agent.run(new AgentMessages.ValidationTask(ValidationPhase.PRE_ANSWER, "What is the annual fee for the card?", retrieval, null),
                new AgentContext("r", "u", 2));
        assertThat(result.verdict()).isEqualTo(Verdict.AMBIGUOUS);
        var specific = agent.run(new AgentMessages.ValidationTask(ValidationPhase.PRE_ANSWER, "What is the annual fee for the Classic debit card?", retrieval, null),
                new AgentContext("r", "u", 2));
        assertThat(specific.verdict()).isEqualTo(Verdict.SUPPORTED);
    }

    @Test
    void agentsCannotUseToolsOutsideTheirAllowList() {
        ToolBox tools = toolBox();
        PolicyValidationAgent policy = new PolicyValidationAgent(tools, new PromptBuilder(new PromptInjectionDetector()));
        assertThatThrownBy(() -> tools.hybridSearch(policy, "q", 3)).isInstanceOf(ToolAccessDeniedException.class);
        KnowledgeRetrievalAgent retrieval = new KnowledgeRetrievalAgent(tools, null);
        assertThatThrownBy(() -> tools.requestCatalog(retrieval)).isInstanceOf(ToolAccessDeniedException.class);
    }

    private ToolBox toolBox() {
        LlmGateway offline = new OfflineLlmGateway();
        return new ToolBox(mock(HybridRetriever.class), new MeteredLlm(offline, mock(AiUsageService.class)));
    }
}
