package com.iti.bmcopilot.copilot;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

/** One question/answer exchange, kept so each employee can see their history and supervisors can audit it. */
@Entity
@Table(name = "copilot_interactions")
public class CopilotInteraction {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "run_id", nullable = false, unique = true, length = 64)
    private String runId;

    @Column(nullable = false, length = 50)
    private String username;

    @Column(nullable = false, columnDefinition = "text")
    private String question;

    @Column(columnDefinition = "text")
    private String answer;

    @Column(nullable = false)
    private boolean refused;

    @Column(name = "refusal_reason", columnDefinition = "text")
    private String refusalReason;

    @Column(nullable = false, length = 20)
    private String mode;

    @Column(columnDefinition = "text")
    private String citations;

    @Column(name = "total_tokens", nullable = false)
    private int totalTokens;

    @Column(name = "estimated_cost_usd", nullable = false, precision = 12, scale = 6)
    private BigDecimal estimatedCostUsd;

    @Column(name = "latency_ms", nullable = false)
    private long latencyMs;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected CopilotInteraction() {
    }

    public CopilotInteraction(String runId, String username, String question, String answer, boolean refused,
                              String refusalReason, String mode, String citations, int totalTokens,
                              BigDecimal estimatedCostUsd, long latencyMs) {
        this.runId = runId;
        this.username = username;
        this.question = question;
        this.answer = answer;
        this.refused = refused;
        this.refusalReason = refusalReason;
        this.mode = mode;
        this.citations = citations;
        this.totalTokens = totalTokens;
        this.estimatedCostUsd = estimatedCostUsd;
        this.latencyMs = latencyMs;
        this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getRunId() { return runId; }
    public String getUsername() { return username; }
    public String getQuestion() { return question; }
    public String getAnswer() { return answer; }
    public boolean isRefused() { return refused; }
    public String getRefusalReason() { return refusalReason; }
    public String getMode() { return mode; }
    public String getCitations() { return citations; }
    public int getTotalTokens() { return totalTokens; }
    public BigDecimal getEstimatedCostUsd() { return estimatedCostUsd; }
    public long getLatencyMs() { return latencyMs; }
    public Instant getCreatedAt() { return createdAt; }
}
