package com.iti.bmcopilot.servicerequest;

import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class RequestViews {
    private final RequestValidator validator;

    public RequestViews(RequestValidator validator) {
        this.validator = validator;
    }

    public RequestDtos.RequestView of(ServiceRequest r) {
        Map<String, String> details = r.detailsMap();
        return new RequestDtos.RequestView(r.getId(), r.getReference(), r.getCategory(), r.getCategory().label(),
                r.getTitle(), details, r.getRequester().getUsername(), r.getRequester().getFullName(), r.getStatus(),
                r.getCreatedAt(), r.getUpdatedAt(), r.getSubmittedAt(),
                r.getDecidedBy() == null ? null : r.getDecidedBy().getUsername(), r.getDecision(),
                r.getDecisionReason(), r.getDecidedAt(), r.getExecutedAt(), r.getExecutionOutcome(),
                validator.missingRequired(r.getCategory(), details), r.getCopilotRunId(), r.getVersion());
    }
}
