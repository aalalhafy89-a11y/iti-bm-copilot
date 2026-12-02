package com.iti.bmcopilot.approval;

import com.iti.bmcopilot.servicerequest.ServiceRequest;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Produces the simulated outcome of an approved request. It does NOT contact any banking system,
 * move money or change accounts; it only generates a fictional ticket reference and message.
 */
@Component
public class SimulatedActionExecutor {

    public record Outcome(String reference, String message) {
    }

    public Outcome execute(ServiceRequest r) {
        Map<String, String> d = r.detailsMap();
        String ref = switch (r.getCategory()) {
            case CARD_SERVICE -> "SIM-CRD-";
            case DIGITAL_BANKING -> "SIM-DGB-";
            case ACCOUNT_SERVICE -> "SIM-ACC-";
            case ADDITIONAL_DOCUMENTATION -> "SIM-DOC-";
        } + String.format("%06d", ThreadLocalRandom.current().nextInt(1_000_000));
        String message = switch (r.getCategory()) {
            case CARD_SERVICE -> "SIMULATED: " + d.get("issueType") + " handling opened for " + d.get("cardType")
                    + " card ending " + d.get("cardLast4") + " of " + d.get("customerId") + ".";
            case DIGITAL_BANKING -> "SIMULATED: " + d.get("issueType") + " ticket opened for " + d.get("channel")
                    + " of " + d.get("customerId") + "; customer will be contacted on the registered mobile.";
            case ACCOUNT_SERVICE -> "SIMULATED: " + d.get("serviceType") + " prepared for account ending "
                    + last4(d.get("accountNumber")) + " of " + d.get("customerId") + ".";
            case ADDITIONAL_DOCUMENTATION -> "SIMULATED: documentation request (" + d.get("documentType")
                    + ") sent to " + d.get("customerId") + ".";
        };
        return new Outcome(ref, message + " Reference " + ref + ". No real banking system was contacted.");
    }

    private static String last4(String s) {
        return s == null || s.length() < 4 ? "????" : s.substring(s.length() - 4);
    }
}
