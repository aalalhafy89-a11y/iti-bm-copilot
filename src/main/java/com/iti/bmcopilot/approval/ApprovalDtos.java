package com.iti.bmcopilot.approval;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Map;

public final class ApprovalDtos {
    private ApprovalDtos() {
    }

    public record ApproveRequest(@Size(max = 1000) String comment, Boolean executeNow) {
        public boolean shouldExecute() {
            return executeNow == null || executeNow;
        }
    }

    public record RejectRequest(@NotBlank(message = "a rejection reason is required") @Size(max = 1000) String reason) {
    }

    public record EditAndApproveRequest(@NotBlank @Size(max = 200) String title,
                                        @NotNull @Size(max = 20) Map<String, @Size(max = 500) String> details,
                                        @NotBlank(message = "a comment explaining the change is required") @Size(max = 1000) String comment,
                                        Boolean executeNow) {
        public boolean shouldExecute() {
            return executeNow == null || executeNow;
        }
    }
}
