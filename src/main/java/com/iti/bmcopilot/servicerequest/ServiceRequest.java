package com.iti.bmcopilot.servicerequest;

import com.iti.bmcopilot.common.ApiException;
import com.iti.bmcopilot.common.JsonSupport;
import com.iti.bmcopilot.identity.AppUser;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.Map;

@Entity
@Table(name = "service_requests")
public class ServiceRequest {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, length = 20)
    private String reference;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private RequestCategory category;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, columnDefinition = "text")
    private String details;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "requester_id", nullable = false)
    private AppUser requester;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private RequestStatus status;

    @Column(name = "copilot_run_id", length = 64)
    private String copilotRunId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "decided_by_id")
    private AppUser decidedBy;

    @Column(length = 30)
    private String decision;

    @Column(name = "decision_reason", columnDefinition = "text")
    private String decisionReason;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "executed_at")
    private Instant executedAt;

    @Column(name = "execution_outcome", columnDefinition = "text")
    private String executionOutcome;

    @Version
    private long version;

    protected ServiceRequest() {
    }

    public ServiceRequest(RequestCategory category, String title, Map<String, String> details, AppUser requester,
                          String copilotRunId) {
        this.category = category;
        this.title = title;
        this.details = JsonSupport.toJson(details);
        this.requester = requester;
        this.copilotRunId = copilotRunId;
        this.status = RequestStatus.DRAFT;
        this.createdAt = Instant.now();
        this.updatedAt = createdAt;
    }

    /** Central guard for every lifecycle change. */
    public void transitionTo(RequestStatus next) {
        if (!status.canTransitionTo(next)) {
            throw ApiException.conflict("Request " + reference + " cannot move from " + status + " to " + next);
        }
        this.status = next;
        this.updatedAt = Instant.now();
        if (next == RequestStatus.PENDING_APPROVAL) {
            this.submittedAt = updatedAt;
        }
    }

    public void updateContent(String title, Map<String, String> details) {
        this.title = title;
        this.details = JsonSupport.toJson(details);
        this.updatedAt = Instant.now();
    }

    public void recordDecision(AppUser supervisor, String decision, String reason) {
        this.decidedBy = supervisor;
        this.decision = decision;
        this.decisionReason = reason;
        this.decidedAt = Instant.now();
    }

    public void recordExecution(String outcome) {
        this.executionOutcome = outcome;
        this.executedAt = Instant.now();
    }

    public void assignReference() {
        this.reference = String.format("SR-%06d", id);
    }

    public boolean isOwnedBy(AppUser user) {
        return requester.getId().equals(user.getId());
    }

    public Map<String, String> detailsMap() {
        return JsonSupport.toStringMap(details);
    }

    public Long getId() { return id; }
    public String getReference() { return reference; }
    public RequestCategory getCategory() { return category; }
    public String getTitle() { return title; }
    public AppUser getRequester() { return requester; }
    public RequestStatus getStatus() { return status; }
    public String getCopilotRunId() { return copilotRunId; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Instant getSubmittedAt() { return submittedAt; }
    public AppUser getDecidedBy() { return decidedBy; }
    public String getDecision() { return decision; }
    public String getDecisionReason() { return decisionReason; }
    public Instant getDecidedAt() { return decidedAt; }
    public Instant getExecutedAt() { return executedAt; }
    public String getExecutionOutcome() { return executionOutcome; }
    public long getVersion() { return version; }
}
