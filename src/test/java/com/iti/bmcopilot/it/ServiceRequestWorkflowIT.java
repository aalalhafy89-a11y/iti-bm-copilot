package com.iti.bmcopilot.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.iti.bmcopilot.approval.ExecutionRecordRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Request lifecycle, approval decisions, audit trail and duplicate-execution prevention (persistence included). */
class ServiceRequestWorkflowIT extends AbstractIntegrationTest {

    @Autowired
    ExecutionRecordRepository executions;

    @Test
    void fullHappyPathDraftSubmitApproveExecute() throws Exception {
        JsonNode created = read(postAs("employee1", "/api/requests", validCardRequest()).andExpect(status().isCreated()));
        long id = created.get("id").asLong();
        assertThat(created.get("status").asText()).isEqualTo("DRAFT");
        assertThat(created.get("reference").asText()).startsWith("SR-");

        postAs("employee1", "/api/requests/" + id + "/submit", null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING_APPROVAL"));

        JsonNode queue = read(getAs("supervisor1", "/api/approvals/queue"));
        assertThat(queue.findValuesAsText("id")).contains(String.valueOf(id));

        getAs("supervisor1", "/api/approvals/" + id).andExpect(jsonPath("$.valid").value(true));

        JsonNode approved = read(postAs("supervisor1", "/api/approvals/" + id + "/approve", Map.of("comment", "Identity verified"))
                .andExpect(status().isOk()));
        assertThat(approved.get("status").asText()).isEqualTo("EXECUTED");
        assertThat(approved.get("decidedBy").asText()).isEqualTo("supervisor1");
        assertThat(approved.get("decision").asText()).isEqualTo("APPROVED");
        assertThat(approved.get("executionOutcome").asText()).startsWith("SIMULATED");

        JsonNode history = read(getAs("employee1", "/api/requests/" + id + "/history"));
        assertThat(history.findValuesAsText("action")).containsExactly("CREATED", "SUBMITTED", "APPROVED", "EXECUTED");

        JsonNode audit = read(getAs("supervisor1", "/api/audit/events?entityType=SERVICE_REQUEST&entityId=" + id));
        assertThat(audit.findValuesAsText("action")).contains("REQUEST_CREATED", "REQUEST_SUBMITTED", "REQUEST_APPROVED", "REQUEST_EXECUTED");
    }

    @Test
    void approveWithoutImmediateExecutionThenExecuteOnce() throws Exception {
        long id = createSubmitted("employee1");
        postAs("supervisor1", "/api/approvals/" + id + "/approve", Map.of("executeNow", false))
                .andExpect(jsonPath("$.status").value("APPROVED"));
        postAs("supervisor1", "/api/approvals/" + id + "/execute", null).andExpect(jsonPath("$.status").value("EXECUTED"));
        // duplicate execution attempt is blocked and recorded
        postAs("supervisor1", "/api/approvals/" + id + "/execute", null).andExpect(status().isConflict());
        postAs("supervisor2", "/api/approvals/" + id + "/execute", null).andExpect(status().isConflict());
        assertThat(executions.countByRequestId(id)).isEqualTo(1);
        JsonNode audit = read(getAs("supervisor1", "/api/audit/events?entityType=SERVICE_REQUEST&entityId=" + id));
        assertThat(audit.findValuesAsText("action")).contains("DUPLICATE_EXECUTION_BLOCKED");
    }

    @Test
    void concurrentExecutionAttemptsExecuteExactlyOnce() throws Exception {
        long id = createSubmitted("employee1");
        postAs("supervisor1", "/api/approvals/" + id + "/approve", Map.of("executeNow", false)).andExpect(status().isOk());
        String t1 = token("supervisor1");
        String t2 = token("supervisor2");
        ExecutorService pool = Executors.newFixedThreadPool(6);
        List<Callable<Integer>> tasks = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            String t = i % 2 == 0 ? t1 : t2;
            tasks.add(() -> mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                    .post("/api/approvals/" + id + "/execute").header("Authorization", "Bearer " + t))
                    .andReturn().getResponse().getStatus());
        }
        List<Integer> codes = new ArrayList<>();
        for (Future<Integer> f : pool.invokeAll(tasks)) {
            codes.add(f.get());
        }
        pool.shutdown();
        assertThat(codes.stream().filter(c -> c == 200).count()).isEqualTo(1);
        assertThat(codes.stream().filter(c -> c == 409).count()).isEqualTo(5);
        assertThat(executions.countByRequestId(id)).isEqualTo(1);
    }

    @Test
    void cannotExecuteBeforeApproval() throws Exception {
        long id = createSubmitted("employee1");
        postAs("supervisor1", "/api/approvals/" + id + "/execute", null).andExpect(status().isConflict());
        getAs("supervisor1", "/api/requests/" + id).andExpect(jsonPath("$.status").value("PENDING_APPROVAL"));
    }

    @Test
    void rejectRequiresReasonAndIsRecorded() throws Exception {
        long id = createSubmitted("employee1");
        postAs("supervisor1", "/api/approvals/" + id + "/reject", Map.of("reason", "")).andExpect(status().isBadRequest());
        JsonNode rejected = read(postAs("supervisor1", "/api/approvals/" + id + "/reject",
                Map.of("reason", "Card was not blocked before the request")).andExpect(status().isOk()));
        assertThat(rejected.get("status").asText()).isEqualTo("REJECTED");
        assertThat(rejected.get("decisionReason").asText()).contains("not blocked");
        // rejected requests cannot be approved or executed afterwards
        postAs("supervisor1", "/api/approvals/" + id + "/approve", Map.of()).andExpect(status().isConflict());
        postAs("supervisor1", "/api/approvals/" + id + "/execute", null).andExpect(status().isConflict());
        // the employee sees the outcome
        getAs("employee1", "/api/requests/" + id).andExpect(jsonPath("$.decision").value("REJECTED"));
    }

    @Test
    void editAndApproveRecordsTheChanges() throws Exception {
        long id = createSubmitted("employee1");
        Map<String, Object> edit = Map.of("title", "Replace stolen Gold debit card",
                "details", Map.of("customerId", "CUST-100200", "cardLast4", "4821", "cardType", "DEBIT", "issueType", "STOLEN"),
                "comment", "Customer confirmed the card was stolen, not lost");
        JsonNode result = read(postAs("supervisor1", "/api/approvals/" + id + "/edit-approve", edit).andExpect(status().isOk()));
        assertThat(result.get("decision").asText()).isEqualTo("EDITED_AND_APPROVED");
        assertThat(result.get("details").get("issueType").asText()).isEqualTo("STOLEN");
        JsonNode history = read(getAs("employee1", "/api/requests/" + id + "/history"));
        JsonNode editEntry = null;
        for (JsonNode h : history) {
            if (h.get("action").asText().equals("EDITED_AND_APPROVED")) {
                editEntry = h;
            }
        }
        assertThat(editEntry).isNotNull();
        assertThat(editEntry.get("changes").asText()).contains("issueType").contains("LOST").contains("STOLEN");
        assertThat(editEntry.get("actor").asText()).isEqualTo("supervisor1");
    }

    @Test
    void editAndApproveRejectsInvalidEdits() throws Exception {
        long id = createSubmitted("employee1");
        Map<String, Object> edit = Map.of("title", "x", "details", Map.of("customerId", "BAD"), "comment", "fix");
        postAs("supervisor1", "/api/approvals/" + id + "/edit-approve", edit).andExpect(status().isBadRequest());
    }

    @Test
    void incompleteRequestCannotBeSubmitted() throws Exception {
        Map<String, Object> incomplete = Map.of("category", "CARD_SERVICE", "title", "Lost card",
                "details", Map.of("customerId", "CUST-100200"));
        long id = read(postAs("employee1", "/api/requests", incomplete).andExpect(status().isCreated())).get("id").asLong();
        JsonNode err = read(postAs("employee1", "/api/requests/" + id + "/submit", null).andExpect(status().isBadRequest()));
        assertThat(err.get("errors").toString()).contains("cardLast4").contains("cardType").contains("issueType");
    }

    @Test
    void invalidFieldFormatsAreRejected() throws Exception {
        Map<String, Object> bad = Map.of("category", "CARD_SERVICE", "title", "Lost card",
                "details", Map.of("customerId", "12345", "cardLast4", "48210", "cardType", "GOLD", "pin", "1234"));
        JsonNode err = read(postAs("employee1", "/api/requests", bad).andExpect(status().isBadRequest()));
        assertThat(err.get("errors").toString()).contains("customerId").contains("cardLast4").contains("cardType").contains("pin: unknown field");
        postAs("employee1", "/api/requests", Map.of("title", "no category", "details", Map.of())).andExpect(status().isBadRequest());
    }

    @Test
    void submittedRequestCannotBeEditedOrResubmittedByEmployee() throws Exception {
        long id = createSubmitted("employee1");
        putAs("employee1", "/api/requests/" + id, Map.of("title", "changed", "details", Map.of())).andExpect(status().isConflict());
        postAs("employee1", "/api/requests/" + id + "/submit", null).andExpect(status().isConflict());
    }

    @Test
    void draftCanBeEditedByOwnerWithHistory() throws Exception {
        long id = read(postAs("employee1", "/api/requests", validCardRequest())).get("id").asLong();
        putAs("employee1", "/api/requests/" + id, Map.of("title", "Replace lost Gold debit card (urgent)",
                "details", Map.of("customerId", "CUST-100200", "cardLast4", "4821", "cardType", "DEBIT", "issueType", "LOST")))
                .andExpect(status().isOk());
        JsonNode history = read(getAs("employee1", "/api/requests/" + id + "/history"));
        assertThat(history.findValuesAsText("action")).containsExactly("CREATED", "EDITED");
    }
}
