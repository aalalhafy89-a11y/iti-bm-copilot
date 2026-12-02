package com.iti.bmcopilot.unit;

import com.iti.bmcopilot.servicerequest.RequestCategory;
import com.iti.bmcopilot.servicerequest.RequestValidator;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RequestValidatorTest {
    private final RequestValidator validator = new RequestValidator();

    @Test
    void completeValidRequestPasses() {
        assertThat(validator.validate(RequestCategory.ACCOUNT_SERVICE, "Statement",
                Map.of("customerId", "CUST-000123", "accountNumber", "1234567890123", "serviceType", "STATEMENT"), true)).isEmpty();
    }

    @Test
    void draftMayBeIncompleteButSubmissionMayNot() {
        Map<String, String> partial = Map.of("customerId", "CUST-000123");
        assertThat(validator.validate(RequestCategory.ACCOUNT_SERVICE, "Statement", partial, false)).isEmpty();
        assertThat(validator.validate(RequestCategory.ACCOUNT_SERVICE, "Statement", partial, true))
                .anyMatch(e -> e.startsWith("accountNumber")).anyMatch(e -> e.startsWith("serviceType"));
    }

    @Test
    void formatsAllowedValuesAndUnknownFieldsAreChecked() {
        var errors = validator.validate(RequestCategory.DIGITAL_BANKING, "OTP",
                Map.of("customerId", "C-1", "channel", "FAX", "issueType", "OTP_NOT_RECEIVED", "registeredMobile", "0201234", "password", "x"), true);
        assertThat(errors).anyMatch(e -> e.startsWith("customerId"))
                .anyMatch(e -> e.startsWith("channel"))
                .anyMatch(e -> e.startsWith("registeredMobile"))
                .anyMatch(e -> e.startsWith("password: unknown field"));
    }

    @Test
    void blankTitleIsRejected() {
        assertThat(validator.validate(RequestCategory.CARD_SERVICE, " ", Map.of(), false)).contains("title: must not be blank");
    }
}
