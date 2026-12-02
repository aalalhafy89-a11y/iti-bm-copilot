package com.iti.bmcopilot.it;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Authentication, role enforcement and object-level authorization through the real REST API. */
class AuthAndSecurityIT extends AbstractIntegrationTest {

    @Test
    void loginReturnsJwtWithRole() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"supervisor1\",\"password\":\"Passw0rd!\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.user.role").value("SUPERVISOR"));
    }

    @Test
    void wrongPasswordIsRejected() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"employee1\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void protectedEndpointsRequireAuthentication() throws Exception {
        mvc.perform(get("/api/requests")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/copilot/ask").contentType(MediaType.APPLICATION_JSON).content("{\"question\":\"hello there\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tamperedTokenIsRejected() throws Exception {
        String token = token("employee1");
        String tampered = token.substring(0, token.length() - 4) + "AAAA";
        mvc.perform(get("/api/requests").header("Authorization", "Bearer " + tampered)).andExpect(status().isUnauthorized());
    }

    @Test
    void healthAndReadinessArePublic() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());
        mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
    }

    @Test
    void employeeCannotUseSupervisorEndpoints() throws Exception {
        long id = createSubmitted("employee1");
        getAs("employee1", "/api/approvals/queue").andExpect(status().isForbidden());
        postAs("employee1", "/api/approvals/" + id + "/approve", Map.of()).andExpect(status().isForbidden());
        postAs("employee1", "/api/approvals/" + id + "/reject", Map.of("reason", "no")).andExpect(status().isForbidden());
        postAs("employee1", "/api/approvals/" + id + "/execute", null).andExpect(status().isForbidden());
        getAs("employee1", "/api/audit/ai-usage").andExpect(status().isForbidden());
        // the request is still pending: nothing was approved or executed
        getAs("employee1", "/api/requests/" + id).andExpect(jsonPath("$.status").value("PENDING_APPROVAL"));
    }

    @Test
    void employeeCannotUploadDocuments() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "x.md", "text/markdown", "# X\n\nhello world text".getBytes());
        mvc.perform(multipart("/api/admin/documents").file(file).header("Authorization", "Bearer " + token("employee1")))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeCannotReadOrEditAnotherEmployeesRequest() throws Exception {
        long id = read(postAs("employee1", "/api/requests", validCardRequest())).get("id").asLong();
        getAs("employee2", "/api/requests/" + id).andExpect(status().isNotFound());
        getAs("employee2", "/api/requests/" + id + "/history").andExpect(status().isNotFound());
        putAs("employee2", "/api/requests/" + id, Map.of("title", "hijack", "details", Map.of())).andExpect(status().isNotFound());
        postAs("employee2", "/api/requests/" + id + "/submit", null).andExpect(status().isNotFound());
        // the list endpoint only returns the caller's own requests
        var mine = read(getAs("employee2", "/api/requests"));
        mine.forEach(r -> assertThat(r.get("requester").asText()).isEqualTo("employee2"));
    }

    @Test
    void supervisorCanReadAnyRequest() throws Exception {
        long id = read(postAs("employee1", "/api/requests", validCardRequest())).get("id").asLong();
        getAs("supervisor1", "/api/requests/" + id).andExpect(status().isOk());
    }

    @Test
    void supervisorCannotApproveOwnRequest() throws Exception {
        long id = createSubmitted("supervisor1");
        postAs("supervisor1", "/api/approvals/" + id + "/approve", Map.of()).andExpect(status().isForbidden());
        postAs("supervisor2", "/api/approvals/" + id + "/approve", Map.of()).andExpect(status().isOk());
    }

    @Test
    void runIdIsEchoedForTracing() throws Exception {
        mvc.perform(get("/actuator/health").header("X-Run-Id", "test-run-12345"))
                .andExpect(r -> assertThat(r.getResponse().getHeader("X-Run-Id")).isEqualTo("test-run-12345"));
    }
}
