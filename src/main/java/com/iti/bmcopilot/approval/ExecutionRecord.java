package com.iti.bmcopilot.approval;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** Proof of a simulated execution. The UNIQUE request_id column makes double execution impossible at DB level. */
@Entity
@Table(name = "execution_records")
public class ExecutionRecord {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "request_id", nullable = false, unique = true)
    private Long requestId;

    @Column(name = "executed_by_id", nullable = false)
    private Long executedById;

    @Column(name = "simulated_ref", nullable = false, length = 40)
    private String simulatedRef;

    @Column(nullable = false, columnDefinition = "text")
    private String outcome;

    @Column(name = "executed_at", nullable = false)
    private Instant executedAt;

    protected ExecutionRecord() {
    }

    public ExecutionRecord(Long requestId, Long executedById, String simulatedRef, String outcome) {
        this.requestId = requestId;
        this.executedById = executedById;
        this.simulatedRef = simulatedRef;
        this.outcome = outcome;
        this.executedAt = Instant.now();
    }

    public Long getId() { return id; }
    public Long getRequestId() { return requestId; }
    public Long getExecutedById() { return executedById; }
    public String getSimulatedRef() { return simulatedRef; }
    public String getOutcome() { return outcome; }
    public Instant getExecutedAt() { return executedAt; }
}
