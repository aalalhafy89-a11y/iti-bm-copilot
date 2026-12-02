package com.iti.bmcopilot.copilot.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.iti.bmcopilot.ai.LlmCall;
import com.iti.bmcopilot.ai.LlmPurpose;
import com.iti.bmcopilot.common.JsonSupport;
import com.iti.bmcopilot.copilot.agent.AgentMessages.PreparationTask;
import com.iti.bmcopilot.copilot.agent.AgentMessages.RequestDraftProposal;
import com.iti.bmcopilot.retrieval.TextTerms;
import com.iti.bmcopilot.servicerequest.FieldSpec;
import com.iti.bmcopilot.servicerequest.RequestCategory;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns the employee's question into a structured service-request draft proposal.
 * Tools: the request catalog (categories and field rules) and, with a real model, an extraction call.
 * It returns a proposal only; it cannot create, submit or approve requests.
 */
@Component
public class RequestPreparationAgent implements Agent<PreparationTask, RequestDraftProposal> {

    private static final Map<RequestCategory, List<String>> KEYWORDS = Map.of(
            RequestCategory.CARD_SERVICE, List.of("card", "debit", "credit", "prepaid", "pin", "lost", "stolen", "damag", "replac", "block"),
            RequestCategory.DIGITAL_BANKING, List.of("internet", "online", "mobile", "app", "otp", "wallet", "digital", "login", "lock", "activat", "devic"),
            RequestCategory.ACCOUNT_SERVICE, List.of("account", "statement", "certificat", "balanc", "dormant", "reactivat", "clos"),
            RequestCategory.ADDITIONAL_DOCUMENTATION, List.of("document", "id", "nation", "proof", "address", "incom", "attorney", "kyc", "expir"));

    private final ToolBox tools;

    public RequestPreparationAgent(ToolBox tools) {
        this.tools = tools;
    }

    @Override
    public String name() {
        return "RequestPreparationAgent";
    }

    @Override
    public Set<AgentTool> allowedTools() {
        return Set.of(AgentTool.REQUEST_CATALOG, AgentTool.LLM_REVIEW);
    }

    @Override
    public String terminationCondition() {
        return "Single pass: returns one draft proposal (possibly with missing fields)";
    }

    @Override
    public RequestDraftProposal run(PreparationTask task, AgentContext ctx) {
        List<RequestCategory> catalog = tools.requestCatalog(this);
        RequestCategory category = classify(task.question(), catalog);
        Map<String, String> fields = extract(task.question(), category);
        if (!tools.modelIsOffline()) {
            mergeModelExtraction(task, ctx, category, fields);
        }
        List<String> missing = category.fields().stream()
                .filter(FieldSpec::required)
                .filter(f -> !fields.containsKey(f.name()))
                .map(FieldSpec::name)
                .toList();
        String title = category.label() + ": " + abbreviate(task.question(), 120);
        String rationale = "Category chosen from the question's wording. "
                + (missing.isEmpty() ? "All required fields were found." : "The employee must complete: " + String.join(", ", missing) + ".")
                + " A supervisor must approve the request before any simulated action runs.";
        return new RequestDraftProposal(category, title, fields, missing, rationale, task.citations(), true);
    }

    static RequestCategory classify(String question, List<RequestCategory> catalog) {
        List<String> terms = TextTerms.terms(question);
        RequestCategory best = RequestCategory.ACCOUNT_SERVICE;
        int bestScore = 0;
        for (RequestCategory c : catalog) {
            int score = 0;
            for (String k : KEYWORDS.getOrDefault(c, List.of())) {
                for (String t : terms) {
                    if (t.startsWith(k)) {
                        score++;
                    }
                }
            }
            if (score > bestScore) {
                bestScore = score;
                best = c;
            }
        }
        return best;
    }

    static Map<String, String> extract(String question, RequestCategory category) {
        Map<String, String> f = new LinkedHashMap<>();
        String q = question.toLowerCase(Locale.ROOT);
        find(question, "CUST-\\d{6}").ifPresent(v -> f.put("customerId", v.toUpperCase(Locale.ROOT)));
        switch (category) {
            case CARD_SERVICE -> {
                find(question, "(?i)(?:ending(?: in)?|last 4(?: digits)?|last four(?: digits)?)\\s*(?:is|:)?\\s*(\\d{4})", 1)
                        .ifPresent(v -> f.put("cardLast4", v));
                if (q.contains("credit")) f.put("cardType", "CREDIT");
                else if (q.contains("prepaid")) f.put("cardType", "PREPAID");
                else if (q.contains("debit")) f.put("cardType", "DEBIT");
                if (q.contains("stolen")) f.put("issueType", "STOLEN");
                else if (q.contains("lost")) f.put("issueType", "LOST");
                else if (q.contains("damag")) f.put("issueType", "DAMAGED");
                else if (q.contains("pin")) f.put("issueType", "PIN_RESET");
                else if (q.contains("limit")) f.put("issueType", "LIMIT_CHANGE");
            }
            case DIGITAL_BANKING -> {
                find(question, "01[0125]\\d{8}").ifPresent(v -> f.put("registeredMobile", v));
                if (q.contains("wallet")) f.put("channel", "WALLET");
                else if (q.contains("mobile app") || q.contains("app")) f.put("channel", "MOBILE_APP");
                else if (q.contains("internet") || q.contains("online")) f.put("channel", "INTERNET_BANKING");
                if (q.contains("otp")) f.put("issueType", "OTP_NOT_RECEIVED");
                else if (q.contains("lock")) f.put("issueType", "LOCKED_ACCOUNT");
                else if (q.contains("new phone") || q.contains("device")) f.put("issueType", "DEVICE_CHANGE");
                else if (q.contains("activat")) f.put("issueType", "ACTIVATION");
            }
            case ACCOUNT_SERVICE -> {
                find(question, "\\b\\d{13}\\b").ifPresent(v -> f.put("accountNumber", v));
                if (q.contains("dormant") || q.contains("reactivat")) f.put("serviceType", "DORMANT_REACTIVATION");
                else if (q.contains("certificate")) f.put("serviceType", "BALANCE_CERTIFICATE");
                else if (q.contains("statement")) f.put("serviceType", "STATEMENT");
                else if (q.contains("close") || q.contains("closure")) f.put("serviceType", "ACCOUNT_CLOSURE");
            }
            case ADDITIONAL_DOCUMENTATION -> {
                if (q.contains("national id") || q.contains("expired id")) f.put("documentType", "NATIONAL_ID_RENEWAL");
                else if (q.contains("address")) f.put("documentType", "PROOF_OF_ADDRESS");
                else if (q.contains("income") || q.contains("salary")) f.put("documentType", "PROOF_OF_INCOME");
                else if (q.contains("attorney")) f.put("documentType", "POWER_OF_ATTORNEY");
            }
        }
        // keep only values that pass the field's validation rule
        f.entrySet().removeIf(e -> category.field(e.getKey()).map(s -> s.validate(e.getValue()) != null).orElse(true));
        return f;
    }

    private void mergeModelExtraction(PreparationTask task, AgentContext ctx, RequestCategory category, Map<String, String> fields) {
        StringBuilder spec = new StringBuilder();
        category.fields().forEach(fs -> spec.append("- ").append(fs.name()).append(": ").append(fs.hint()).append('\n'));
        String system = "Extract service-request fields from the employee's text. Use only values explicitly present. "
                + "Respond with JSON mapping field name to value; omit unknown fields.";
        String user = "Fields:\n" + spec + "\nText:\n" + task.question().replace("<", "&lt;");
        try {
            String text = tools.review(this, new LlmCall(ctx.runId(), ctx.username(), name(), LlmPurpose.REQUEST_EXTRACTION,
                    system, user, null)).text();
            int s = text.indexOf('{');
            int e = text.lastIndexOf('}');
            if (s < 0 || e <= s) {
                return;
            }
            JsonNode node = JsonSupport.MAPPER.readTree(text.substring(s, e + 1));
            node.fields().forEachRemaining(en -> category.field(en.getKey()).ifPresent(fs -> {
                String v = en.getValue().asText();
                // never trust a model value that is not literally in the employee's text or fails validation
                if (!fields.containsKey(fs.name()) && fs.validate(v) == null && !v.isBlank()
                        && (task.question().contains(v) || !fs.allowedValues().isEmpty())) {
                    fields.put(fs.name(), v);
                }
            }));
        } catch (Exception ignored) {
            // rule-based extraction remains
        }
    }

    private static java.util.Optional<String> find(String text, String regex) {
        return find(text, regex, 0);
    }

    private static java.util.Optional<String> find(String text, String regex, int group) {
        Matcher m = Pattern.compile(regex).matcher(text);
        return m.find() ? java.util.Optional.of(m.group(group)) : java.util.Optional.empty();
    }

    private static String abbreviate(String s, int max) {
        String t = s.strip().replaceAll("\\s+", " ");
        return t.length() <= max ? t : t.substring(0, max - 3) + "...";
    }
}
