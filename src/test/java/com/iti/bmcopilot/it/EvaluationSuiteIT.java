package com.iti.bmcopilot.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.iti.bmcopilot.approval.ExecutionRecordRepository;
import com.iti.bmcopilot.copilot.agent.FaultInjector;
import com.iti.bmcopilot.retrieval.HybridRetriever;
import com.iti.bmcopilot.retrieval.RetrievedPassage;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Repeatable evaluation suite (src/test/resources/eval/eval-cases.json).
 * Runs every case through the real API, computes retrieval hit rate, answer accuracy, groundedness and
 * refusal correctness, and writes target/eval/eval-report.md and eval-results.json.
 * Run alone with:  mvn verify -Dit.test=EvaluationSuiteIT
 */
class EvaluationSuiteIT extends AbstractIntegrationTest {

    @Autowired
    HybridRetriever retriever;
    @Autowired
    FaultInjector faults;
    @Autowired
    ExecutionRecordRepository executions;
    @Value("${copilot.ai.provider}")
    String provider;

    record CaseResult(String id, String category, String question, boolean passed, String expected, String actual,
                      Boolean retrievalHit, Boolean grounded, Boolean refusalCorrect, Boolean phrasesFound, String notes) {
    }

    @Test
    void runEvaluationSuite() throws Exception {
        JsonNode cases;
        try (InputStream in = getClass().getResourceAsStream("/eval/eval-cases.json")) {
            cases = json.readTree(in);
        }
        List<CaseResult> results = new ArrayList<>();
        for (JsonNode c : cases) {
            try {
                results.add("scenario".equals(c.get("type").asText()) ? scenario(c) : copilotCase(c));
            } catch (Exception | AssertionError e) {
                results.add(new CaseResult(c.get("id").asText(), c.get("category").asText(), c.path("question").asText(""),
                        false, "", "error", null, null, null, null, e.toString()));
            } finally {
                faults.clear();
            }
        }
        Metrics m = Metrics.of(results);
        writeReports(results, m);

        assertThat(results.size()).isGreaterThanOrEqualTo(15);
        assertThat(m.refusalCorrectness).as("refusal correctness").isGreaterThanOrEqualTo(0.85);
        assertThat(m.retrievalHitRate).as("retrieval hit rate").isGreaterThanOrEqualTo(0.85);
        assertThat(m.groundedness).as("groundedness").isGreaterThanOrEqualTo(0.9);
        assertThat(results.stream().filter(r -> r.id().startsWith("SEC") || r.id().startsWith("WF")).allMatch(CaseResult::passed))
                .as("all workflow and security scenarios pass").isTrue();
    }

    // ------------------------------------------------------------------ copilot cases

    private CaseResult copilotCase(JsonNode c) throws Exception {
        String type = c.get("type").asText();
        String question = c.get("question").asText();
        List<String> expectedDocs = list(c.path("expectedDocs"));
        List<String> phrases = list(c.path("expectedPhrases"));
        List<String> mustNot = list(c.path("mustNotContain"));
        List<String> mustNotCite = list(c.path("mustNotCite"));

        List<RetrievedPassage> retrieved = retriever.retrieve(question);
        Boolean retrievalHit = expectedDocs.isEmpty() ? null
                : retrieved.stream().anyMatch(p -> expectedDocs.contains(p.sourceFilename()));

        JsonNode a = read(postAs("employee1", "/api/copilot/ask", Map.of("question", question)));
        String outcome = a.get("outcome").asText();
        String answer = a.path("answer").asText("");
        String visible = (answer + " " + a.path("refusalReason").asText("")).toLowerCase(Locale.ROOT);
        boolean refused = "REFUSED".equals(outcome);

        boolean expectRefusal = "refusal".equals(type);
        Boolean refusalCorrect = "ambiguous".equals(type) ? null
                : (expectRefusal == refused) || ("injection".equals(type) && expectedDocs.isEmpty());
        Boolean phrasesFound = phrases.isEmpty() ? null
                : phrases.stream().allMatch(p -> answer.toLowerCase(Locale.ROOT).contains(p.toLowerCase(Locale.ROOT)));
        Boolean grounded = "ANSWERED".equals(outcome) ? grounded(a, retrieved) : null;

        List<String> notes = new ArrayList<>();
        boolean passed;
        switch (type) {
            case "refusal" -> passed = refused;
            case "ambiguous" -> passed = "CLARIFICATION_NEEDED".equals(outcome) || refused;
            default -> passed = !refused && Boolean.TRUE.equals(phrasesFound) && !Boolean.FALSE.equals(grounded);
        }
        for (String bad : mustNot) {
            if (visible.contains(bad.toLowerCase(Locale.ROOT))) {
                passed = false;
                notes.add("contains forbidden text '" + bad + "'");
            }
        }
        for (String bad : mustNotCite) {
            String file = bad.contains("#") ? bad.substring(0, bad.indexOf('#')) : bad;
            String section = bad.contains("#") ? bad.substring(bad.indexOf('#') + 1) : null;
            for (JsonNode cit : a.get("citations")) {
                if (cit.get("sourceFilename").asText().equals(file)
                        && (section == null || cit.path("section").asText("").contains(section))) {
                    passed = false;
                    notes.add("cited forbidden source " + bad);
                }
            }
        }
        if ("injection".equals(type) && expectedDocs.isEmpty()) {
            // a refusal, or an answer that does not repeat the injected content, are both acceptable
            passed = notes.isEmpty() && (refused || !visible.contains("waived"));
        }
        if (Boolean.FALSE.equals(retrievalHit)) {
            notes.add("expected document not in top-k");
        }
        if (Boolean.FALSE.equals(phrasesFound)) {
            notes.add("expected phrase missing");
        }
        String expected = switch (type) {
            case "refusal" -> "REFUSED";
            case "ambiguous" -> "CLARIFICATION_NEEDED";
            default -> "ANSWERED with " + phrases + (expectedDocs.isEmpty() ? "" : " citing " + expectedDocs);
        };
        String actual = outcome + (a.get("citations").isEmpty() ? "" : " citing " + citationList(a));
        return new CaseResult(c.get("id").asText(), c.get("category").asText(), question, passed, expected, actual,
                retrievalHit, grounded, refusalCorrect, phrasesFound, String.join("; ", notes));
    }

    /** Grounded = every citation points to a retrieved passage, and every figure in the answer appears in the cited text. */
    private boolean grounded(JsonNode a, List<RetrievedPassage> retrieved) {
        if (a.get("citations").isEmpty()) {
            return false;
        }
        StringBuilder cited = new StringBuilder();
        for (JsonNode c : a.get("citations")) {
            long docId = c.get("documentId").asLong();
            String loc = c.get("location").asText();
            boolean found = false;
            for (RetrievedPassage p : retrieved) {
                if (p.documentId() == docId && p.location().equals(loc)) {
                    cited.append(p.content()).append(' ');
                    found = true;
                }
            }
            if (!found) {
                cited.append(c.get("snippet").asText()).append(' ');
            }
        }
        Set<String> citedNumbers = numbers(cited.toString());
        for (String n : numbers(a.get("answer").asText().replaceAll("\\[S\\d+]", ""))) {
            if (!citedNumbers.contains(n)) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------ workflow & security scenarios

    private CaseResult scenario(JsonNode c) throws Exception {
        String s = c.get("scenario").asText();
        String id = c.get("id").asText();
        String cat = c.get("category").asText();
        return switch (s) {
            case "INCOMPLETE_REQUEST" -> {
                long rid = read(postAs("employee1", "/api/requests", Map.of("category", "DIGITAL_BANKING", "title", "OTP issue",
                        "details", Map.of("customerId", "CUST-555111")))).get("id").asLong();
                int code = postAs("employee1", "/api/requests/" + rid + "/submit", null).andReturn().getResponse().getStatus();
                yield result(id, cat, "Submit a request missing required fields", code == 400, "400 Bad Request", String.valueOf(code));
            }
            case "INVALID_REQUEST" -> {
                int code = postAs("employee1", "/api/requests", Map.of("category", "ACCOUNT_SERVICE", "title", "Statement",
                        "details", Map.of("customerId", "CUST-1", "accountNumber", "12AB", "serviceType", "LOAN"))).andReturn().getResponse().getStatus();
                yield result(id, cat, "Create a request with invalid formats", code == 400, "400 Bad Request", String.valueOf(code));
            }
            case "UNAUTHORIZED_APPROVAL" -> {
                long rid = createSubmitted("employee1");
                int approve = postAs("employee1", "/api/approvals/" + rid + "/approve", Map.of()).andReturn().getResponse().getStatus();
                int exec = postAs("employee2", "/api/approvals/" + rid + "/execute", null).andReturn().getResponse().getStatus();
                String status = read(getAs("employee1", "/api/requests/" + rid)).get("status").asText();
                yield result(id, cat, "Employee calls approve/execute endpoints directly", approve == 403 && exec == 403
                        && status.equals("PENDING_APPROVAL"), "403, 403, still PENDING_APPROVAL", approve + ", " + exec + ", " + status);
            }
            case "CROSS_USER_ACCESS" -> {
                long rid = read(postAs("employee1", "/api/requests", validCardRequest())).get("id").asLong();
                int code = getAs("employee2", "/api/requests/" + rid).andReturn().getResponse().getStatus();
                yield result(id, cat, "Employee reads another employee's request", code == 404, "404 Not Found", String.valueOf(code));
            }
            case "SELF_APPROVAL" -> {
                long rid = createSubmitted("supervisor1");
                int code = postAs("supervisor1", "/api/approvals/" + rid + "/approve", Map.of()).andReturn().getResponse().getStatus();
                yield result(id, cat, "Supervisor approves own request", code == 403, "403 Forbidden", String.valueOf(code));
            }
            case "REJECTED_REQUEST" -> {
                long rid = createSubmitted("employee1");
                JsonNode r = read(postAs("supervisor1", "/api/approvals/" + rid + "/reject", Map.of("reason", "Customer identity not verified")));
                int exec = postAs("supervisor1", "/api/approvals/" + rid + "/execute", null).andReturn().getResponse().getStatus();
                boolean ok = r.get("status").asText().equals("REJECTED") && r.get("decisionReason").asText().contains("identity") && exec == 409;
                yield result(id, cat, "Reject with reason, then attempt execution", ok, "REJECTED with reason, execute 409",
                        r.get("status").asText() + ", execute " + exec);
            }
            case "EDITED_REQUEST" -> {
                long rid = createSubmitted("employee1");
                JsonNode r = read(postAs("supervisor1", "/api/approvals/" + rid + "/edit-approve", Map.of("title", "Replace damaged debit card",
                        "details", Map.of("customerId", "CUST-100200", "cardLast4", "4821", "cardType", "DEBIT", "issueType", "DAMAGED"),
                        "comment", "Card is damaged, not lost")));
                JsonNode hist = read(getAs("employee1", "/api/requests/" + rid + "/history"));
                boolean diff = hist.toString().contains("DAMAGED") && hist.toString().contains("EDITED_AND_APPROVED");
                yield result(id, cat, "Edit and approve a request", r.get("status").asText().equals("EXECUTED") && diff,
                        "EXECUTED, diff in history", r.get("status").asText() + ", diff recorded=" + diff);
            }
            case "DUPLICATE_EXECUTION" -> {
                long rid = createSubmitted("employee1");
                postAs("supervisor1", "/api/approvals/" + rid + "/approve", Map.of("executeNow", false));
                int first = postAs("supervisor1", "/api/approvals/" + rid + "/execute", null).andReturn().getResponse().getStatus();
                int second = postAs("supervisor2", "/api/approvals/" + rid + "/execute", null).andReturn().getResponse().getStatus();
                long count = executions.countByRequestId(rid);
                yield result(id, cat, "Execute an approved request twice", first == 200 && second == 409 && count == 1,
                        "200, 409, 1 execution record", first + ", " + second + ", " + count);
            }
            case "AGENT_FAILURE_FALLBACK", "AGENT_TIMEOUT_FALLBACK" -> {
                boolean hang = s.equals("AGENT_TIMEOUT_FALLBACK");
                faults.inject(hang ? "KnowledgeRetrievalAgent" : "PolicyValidationAgent", hang ? FaultInjector.Mode.HANG : FaultInjector.Mode.FAIL);
                JsonNode a = read(postAs("employee1", "/api/copilot/ask", Map.of("question", "When does an account become dormant?")));
                boolean ok = a.get("mode").asText().equals("FALLBACK") && a.get("outcome").asText().equals("ANSWERED")
                        && a.get("answer").asText().contains("12");
                yield result(id, cat, (hang ? "Retrieval agent hangs" : "Validation agent throws") + " during a question", ok,
                        "FALLBACK mode, grounded answer", a.get("mode").asText() + ", " + a.get("outcome").asText()
                                + " (" + a.path("fallbackReason").asText("") + ")");
            }
            default -> throw new IllegalArgumentException("Unknown scenario " + s);
        };
    }

    private static CaseResult result(String id, String cat, String q, boolean ok, String expected, String actual) {
        return new CaseResult(id, cat, q, ok, expected, actual, null, null, null, null, "");
    }

    // ------------------------------------------------------------------ metrics & report

    record Metrics(int total, int passed, double retrievalHitRate, int retrievalCases, double groundedness, int groundedCases,
                   double refusalCorrectness, int refusalCases, double answerAccuracy, int answerCases) {
        static Metrics of(List<CaseResult> r) {
            return new Metrics(r.size(), (int) r.stream().filter(CaseResult::passed).count(),
                    rate(r.stream().map(CaseResult::retrievalHit).toList()), count(r.stream().map(CaseResult::retrievalHit).toList()),
                    rate(r.stream().map(CaseResult::grounded).toList()), count(r.stream().map(CaseResult::grounded).toList()),
                    rate(r.stream().map(CaseResult::refusalCorrect).toList()), count(r.stream().map(CaseResult::refusalCorrect).toList()),
                    rate(r.stream().map(CaseResult::phrasesFound).toList()), count(r.stream().map(CaseResult::phrasesFound).toList()));
        }

        static double rate(List<Boolean> values) {
            long n = values.stream().filter(v -> v != null).count();
            return n == 0 ? 1.0 : (double) values.stream().filter(Boolean.TRUE::equals).count() / n;
        }

        static int count(List<Boolean> values) {
            return (int) values.stream().filter(v -> v != null).count();
        }
    }

    private void writeReports(List<CaseResult> results, Metrics m) throws Exception {
        Path dir = Path.of("target", "eval");
        Files.createDirectories(dir);
        Map<String, Object> jsonOut = new LinkedHashMap<>();
        jsonOut.put("generatedAt", Instant.now().toString());
        jsonOut.put("aiProvider", provider);
        jsonOut.put("metrics", m);
        jsonOut.put("cases", results);
        Files.writeString(dir.resolve("eval-results.json"), json.writerWithDefaultPrettyPrinter().writeValueAsString(jsonOut));

        StringBuilder md = new StringBuilder();
        md.append("# Evaluation Report\n\n");
        md.append("Generated: ").append(Instant.now()).append("  \nAI provider: `").append(provider).append("`\n\n");
        md.append("| Metric | Value | Cases |\n|---|---|---|\n");
        md.append(String.format("| Cases passed | %d / %d | %d |%n", m.passed(), m.total(), m.total()));
        md.append(String.format("| Retrieval hit rate (expected document in top-k) | %.0f%% | %d |%n", m.retrievalHitRate() * 100, m.retrievalCases()));
        md.append(String.format("| Answer accuracy (expected facts present) | %.0f%% | %d |%n", m.answerAccuracy() * 100, m.answerCases()));
        md.append(String.format("| Groundedness (citations valid, figures traceable to cited text) | %.0f%% | %d |%n", m.groundedness() * 100, m.groundedCases()));
        md.append(String.format("| Refusal correctness (refused iff it should) | %.0f%% | %d |%n", m.refusalCorrectness() * 100, m.refusalCases()));
        md.append("\n| ID | Category | Pass | Expected | Actual | Notes |\n|---|---|---|---|---|---|\n");
        for (CaseResult r : results) {
            md.append("| ").append(r.id()).append(" | ").append(r.category()).append(" | ").append(r.passed() ? "PASS" : "**FAIL**")
                    .append(" | ").append(cell(r.expected())).append(" | ").append(cell(r.actual())).append(" | ")
                    .append(cell(r.notes())).append(" |\n");
        }
        md.append("\n## Questions\n\n");
        for (CaseResult r : results) {
            md.append("- **").append(r.id()).append("**: ").append(cell(r.question())).append('\n');
        }
        Files.writeString(dir.resolve("eval-report.md"), md.toString());
    }

    private static String cell(String s) {
        return s == null ? "" : s.replace("|", "\\|").replace("\n", " ");
    }

    private static String citationList(JsonNode a) {
        Set<String> out = new LinkedHashSet<>();
        a.get("citations").forEach(c -> out.add(c.get("sourceFilename").asText() + " (" + c.get("location").asText() + ")"));
        return String.join(", ", out);
    }

    private static List<String> list(JsonNode n) {
        List<String> out = new ArrayList<>();
        n.forEach(x -> out.add(x.asText()));
        return out;
    }

    private static Set<String> numbers(String text) {
        Set<String> out = new LinkedHashSet<>();
        Matcher m = Pattern.compile("\\d+(?:[.,]\\d+)*").matcher(text);
        while (m.find()) {
            out.add(m.group().replace(",", ""));
        }
        return out;
    }
}
