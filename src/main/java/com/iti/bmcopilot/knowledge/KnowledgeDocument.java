package com.iti.bmcopilot.knowledge;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "documents")
public class KnowledgeDocument {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String title;

    @Column(name = "source_filename", nullable = false)
    private String sourceFilename;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private DocumentFormat format;

    @Column(name = "content_hash", nullable = false, unique = true, length = 64)
    private String contentHash;

    @Column(name = "doc_version", nullable = false, length = 40)
    private String docVersion;

    @Column(name = "page_count", nullable = false)
    private int pageCount;

    @Column(name = "chunk_count", nullable = false)
    private int chunkCount;

    @Column(name = "embedding_model", nullable = false, length = 80)
    private String embeddingModel = "unknown";

    @Column(name = "ingested_at", nullable = false)
    private Instant ingestedAt;

    protected KnowledgeDocument() {
    }

    public KnowledgeDocument(String title, String sourceFilename, DocumentFormat format, String contentHash,
                             String docVersion, int pageCount) {
        this.title = title;
        this.sourceFilename = sourceFilename;
        this.format = format;
        this.contentHash = contentHash;
        this.docVersion = docVersion;
        this.pageCount = pageCount;
        this.ingestedAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getTitle() { return title; }
    public String getSourceFilename() { return sourceFilename; }
    public DocumentFormat getFormat() { return format; }
    public String getContentHash() { return contentHash; }
    public String getDocVersion() { return docVersion; }
    public int getPageCount() { return pageCount; }
    public int getChunkCount() { return chunkCount; }
    public Instant getIngestedAt() { return ingestedAt; }

    public String getEmbeddingModel() { return embeddingModel; }

    public void setEmbeddingModel(String embeddingModel) {
        this.embeddingModel = embeddingModel;
    }

    public void setChunkCount(int chunkCount) {
        this.chunkCount = chunkCount;
    }
}
