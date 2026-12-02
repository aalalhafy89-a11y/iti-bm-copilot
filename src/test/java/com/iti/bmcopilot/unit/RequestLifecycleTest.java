package com.iti.bmcopilot.unit;

import com.iti.bmcopilot.common.ApiException;
import com.iti.bmcopilot.identity.AppUser;
import com.iti.bmcopilot.identity.Role;
import com.iti.bmcopilot.servicerequest.RequestCategory;
import com.iti.bmcopilot.servicerequest.RequestStatus;
import com.iti.bmcopilot.servicerequest.ServiceRequest;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static com.iti.bmcopilot.servicerequest.RequestStatus.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RequestLifecycleTest {

    @Test
    void allowedTransitions() {
        assertThat(DRAFT.canTransitionTo(PENDING_APPROVAL)).isTrue();
        assertThat(PENDING_APPROVAL.canTransitionTo(APPROVED)).isTrue();
        assertThat(PENDING_APPROVAL.canTransitionTo(REJECTED)).isTrue();
        assertThat(APPROVED.canTransitionTo(EXECUTED)).isTrue();
    }

    @Test
    void forbiddenTransitions() {
        assertThat(DRAFT.canTransitionTo(APPROVED)).isFalse();
        assertThat(DRAFT.canTransitionTo(EXECUTED)).isFalse();
        assertThat(PENDING_APPROVAL.canTransitionTo(EXECUTED)).isFalse();
        assertThat(REJECTED.canTransitionTo(APPROVED)).isFalse();
        assertThat(EXECUTED.canTransitionTo(EXECUTED)).isFalse();
        assertThat(REJECTED.isTerminal()).isTrue();
        assertThat(EXECUTED.isTerminal()).isTrue();
    }

    @Test
    void entityRejectsSkippingApproval() {
        ServiceRequest r = new ServiceRequest(RequestCategory.CARD_SERVICE, "t", Map.of(),
                new AppUser("u", "h", "n", "b", Role.EMPLOYEE), null);
        assertThatThrownBy(() -> r.transitionTo(RequestStatus.EXECUTED)).isInstanceOf(ApiException.class);
        r.transitionTo(PENDING_APPROVAL);
        assertThat(r.getSubmittedAt()).isNotNull();
        r.transitionTo(APPROVED);
        r.transitionTo(EXECUTED);
        assertThatThrownBy(() -> r.transitionTo(EXECUTED)).isInstanceOf(ApiException.class);
    }
}
