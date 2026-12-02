package com.iti.bmcopilot.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Base class for integration tests: one real PostgreSQL + pgvector container (Testcontainers) shared by
 * all test classes, the full Spring context, the real corpus ingested at start-up, and the offline
 * deterministic AI provider so results are repeatable (set EVAL_AI_PROVIDER=ollama plus SPRING_AI_CHAT/
 * SPRING_AI_EMBEDDING=ollama to run the same tests against a real model).
 */
@SpringBootTest(properties = {
        "copilot.ai.provider=${EVAL_AI_PROVIDER:offline}",
        "copilot.orchestrator.step-timeout-ms=${EVAL_STEP_TIMEOUT_MS:4000}",
        "copilot.orchestrator.total-timeout-ms=${EVAL_TOTAL_TIMEOUT_MS:20000}",
        "logging.structured.format.console=",
        "copilot.knowledge.corpus-dir=corpus"
})
@AutoConfigureMockMvc
public abstract class AbstractIntegrationTest {

    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres"));

    static {
        POSTGRES.start();
    }

    private static final Map<String, String> TOKENS = new ConcurrentHashMap<>();
    protected static final String PASSWORD = "Passw0rd!";

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected ObjectMapper json;

    protected String token(String username) throws Exception {
        String cached = TOKENS.get(username);
        if (cached != null) {
            return cached;
        }
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("username", username, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String token = json.readTree(body).get("accessToken").asText();
        TOKENS.put(username, token);
        return token;
    }

    protected ResultActions call(MockHttpServletRequestBuilder req, String username, Object body) throws Exception {
        if (username != null) {
            req.header("Authorization", "Bearer " + token(username));
        }
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        return mvc.perform(req);
    }

    protected ResultActions getAs(String user, String url) throws Exception {
        return call(get(url), user, null);
    }

    protected ResultActions postAs(String user, String url, Object body) throws Exception {
        return call(post(url), user, body);
    }

    protected ResultActions putAs(String user, String url, Object body) throws Exception {
        return call(put(url), user, body);
    }

    protected JsonNode read(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }

    protected static Map<String, Object> validCardRequest() {
        return Map.of("category", "CARD_SERVICE", "title", "Replace lost Gold debit card",
                "details", Map.of("customerId", "CUST-100200", "cardLast4", "4821", "cardType", "DEBIT", "issueType", "LOST"));
    }

    /** Creates and submits a valid request as the given employee and returns its id. */
    protected long createSubmitted(String employee) throws Exception {
        long id = read(postAs(employee, "/api/requests", validCardRequest()).andExpect(status().isCreated())).get("id").asLong();
        postAs(employee, "/api/requests/" + id + "/submit", null).andExpect(status().isOk());
        return id;
    }
}
