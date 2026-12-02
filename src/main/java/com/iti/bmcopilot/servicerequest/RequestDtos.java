package com.iti.bmcopilot.servicerequest;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class RequestDtos {
    private RequestDtos() {
    }

    public record CreateRequest(@NotNull RequestCategory category,
                                @NotBlank @Size(max = 200) String title,
                                @NotNull @Size(max = 20) Map<String, @Size(max = 500) String> details,
                                @Pattern(regexp = "[A-Za-z0-9-]{8,64}") String copilotRunId) {
    }

    public record UpdateRequest(@NotBlank @Size(max = 200) String title,
                                @NotNull @Size(max = 20) Map<String, @Size(max = 500) String> details) {
    }

    public record RequestView(Long id, String reference, RequestCategory category, String categoryLabel, String title,
                              Map<String, String> details, String requester, String requesterName,
                              RequestStatus status, Instant createdAt, Instant updatedAt, Instant submittedAt,
                              String decidedBy, String decision, String decisionReason, Instant decidedAt,
                              Instant executedAt, String executionOutcome, List<String> missingRequiredFields,
                              String copilotRunId, long version) {
    }

    public record HistoryView(Long id, String actor, String action, RequestStatus fromStatus, RequestStatus toStatus,
                              String changes, String comment, Instant createdAt) {
        static HistoryView of(RequestHistoryEntry h) {
            return new HistoryView(h.getId(), h.getActor().getUsername(), h.getAction(), h.getFromStatus(),
                    h.getToStatus(), h.getChanges(), h.getComment(), h.getCreatedAt());
        }
    }

    public record CategoryView(RequestCategory category, String label, List<FieldSpec> fields) {
    }
}
