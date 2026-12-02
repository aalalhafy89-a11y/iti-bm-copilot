package com.iti.bmcopilot.servicerequest;

import java.util.List;
import java.util.Optional;

/**
 * Simulated service-request categories with their required fields and validation rules.
 * All identifiers are synthetic formats (CUST-123456, 13-digit account numbers).
 */
public enum RequestCategory {
    CARD_SERVICE("Card service inquiry", List.of(
            FieldSpec.text("customerId", "Customer ID", true, "CUST-\\d{6}", "format CUST-123456"),
            FieldSpec.text("cardLast4", "Card last 4 digits", true, "\\d{4}", "exactly 4 digits"),
            FieldSpec.choice("cardType", "Card type", true, List.of("DEBIT", "CREDIT", "PREPAID")),
            FieldSpec.choice("issueType", "Issue", true, List.of("LOST", "STOLEN", "DAMAGED", "PIN_RESET", "LIMIT_CHANGE")),
            FieldSpec.text("notes", "Notes", false, null, "free text"))),
    DIGITAL_BANKING("Digital banking support", List.of(
            FieldSpec.text("customerId", "Customer ID", true, "CUST-\\d{6}", "format CUST-123456"),
            FieldSpec.choice("channel", "Channel", true, List.of("INTERNET_BANKING", "MOBILE_APP", "WALLET")),
            FieldSpec.choice("issueType", "Issue", true, List.of("LOCKED_ACCOUNT", "ACTIVATION", "OTP_NOT_RECEIVED", "DEVICE_CHANGE")),
            FieldSpec.text("registeredMobile", "Registered mobile", true, "01[0125]\\d{8}", "Egyptian mobile, 11 digits starting 010/011/012/015"),
            FieldSpec.text("notes", "Notes", false, null, "free text"))),
    ACCOUNT_SERVICE("Account service inquiry", List.of(
            FieldSpec.text("customerId", "Customer ID", true, "CUST-\\d{6}", "format CUST-123456"),
            FieldSpec.text("accountNumber", "Account number", true, "\\d{13}", "13 digits"),
            FieldSpec.choice("serviceType", "Service", true, List.of("STATEMENT", "BALANCE_CERTIFICATE", "DORMANT_REACTIVATION", "ACCOUNT_CLOSURE")),
            FieldSpec.text("periodMonths", "Statement period (months)", false, "([1-9]|1[0-2])", "1 to 12"),
            FieldSpec.text("notes", "Notes", false, null, "free text"))),
    ADDITIONAL_DOCUMENTATION("Request requiring additional documentation", List.of(
            FieldSpec.text("customerId", "Customer ID", true, "CUST-\\d{6}", "format CUST-123456"),
            FieldSpec.choice("documentType", "Missing document", true, List.of("NATIONAL_ID_RENEWAL", "PROOF_OF_ADDRESS", "PROOF_OF_INCOME", "POWER_OF_ATTORNEY")),
            FieldSpec.text("reason", "Reason", true, ".{10,500}", "at least 10 characters"),
            FieldSpec.text("notes", "Notes", false, null, "free text")));

    private final String label;
    private final List<FieldSpec> fields;

    RequestCategory(String label, List<FieldSpec> fields) {
        this.label = label;
        this.fields = fields;
    }

    public String label() {
        return label;
    }

    public List<FieldSpec> fields() {
        return fields;
    }

    public Optional<FieldSpec> field(String name) {
        return fields.stream().filter(f -> f.name().equals(name)).findFirst();
    }
}
