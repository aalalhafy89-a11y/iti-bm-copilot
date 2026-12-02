package com.iti.bmcopilot.knowledge;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** Record of one ingestion attempt with per-stage timings, kept for traceability. */
@Entity
@Table(name = "ingestion_runs")
public class IngestionRun {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "run_id", nullable = false, length = 64)
    private String runId;

    @Column(nullable = false)
    private String filename;

    @Column(name = "document_id")
    private Long documentId;

    @Column(nullable = false, length = 20)
    private String status;

    @Column(nullable = false, columnDefinition = "text")
    private String stages;

    @Column(columnDefinition = "text")
    private String message;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    protected IngestionRun() {
    }

    public IngestionRun(String runId, String filename, Long documentId, String status, String stages, String message,
                        Instant startedAt) {
        this.runId = runId;
        this.filename = filename;
        this.documentId = documentId;
        this.status = status;
        this.stages = stages;
        this.message = message;
        this.startedAt = startedAt;
        this.finishedAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getRunId() { return runId; }
    public String getFilename() { return filename; }
    public Long getDocumentId() { return documentId; }
    public String getStatus() { return status; }
    public String getStages() { return stages; }
    public String getMessage() { return message; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getFinishedAt() { return finishedAt; }
}
