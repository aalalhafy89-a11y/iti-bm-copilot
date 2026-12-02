package com.iti.bmcopilot.servicerequest;

import java.util.Map;
import java.util.Set;

/**
 * Lifecycle: DRAFT -> PENDING_APPROVAL -> APPROVED -> EXECUTED, or PENDING_APPROVAL -> REJECTED.
 * Every status change goes through {@link #canTransitionTo}; anything else is a conflict.
 */
public enum RequestStatus {
    DRAFT, PENDING_APPROVAL, APPROVED, REJECTED, EXECUTED;

    private static final Map<RequestStatus, Set<RequestStatus>> ALLOWED = Map.of(
            DRAFT, Set.of(PENDING_APPROVAL),
            PENDING_APPROVAL, Set.of(APPROVED, REJECTED),
            APPROVED, Set.of(EXECUTED),
            REJECTED, Set.of(),
            EXECUTED, Set.of());

    public boolean canTransitionTo(RequestStatus next) {
        return ALLOWED.get(this).contains(next);
    }

    public boolean isTerminal() {
        return ALLOWED.get(this).isEmpty();
    }
}
