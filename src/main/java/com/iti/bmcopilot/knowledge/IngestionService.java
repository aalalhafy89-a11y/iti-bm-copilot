package com.iti.bmcopilot.knowledge;

import com.iti.bmcopilot.audit.AuditService;
import com.iti.bmcopilot.common.ApiException;
import com.iti.bmcopilot.common.JsonSupport;
import com.iti.bmcopilot.common.RunContext;
import com.iti.bmcopilot.knowledge.pipeline.ChunkEmbedder;
import com.iti.bmcopilot.knowledge.pipeline.ChunkIndexer;
import com.iti.bmcopilot.knowledge.pipeline.DocumentExtractor;
import com.iti.bmcopilot.knowledge.pipeline.ExtractedDocument;
import com.iti.bmcopilot.knowledge.pipeline.TextChunk;
import com.iti.bmcopilot.knowledge.pipeline.TextChunker;
import com.iti.bmcopilot.knowledge.pipeline.TextCleaner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Runs the ingestion pipeline: dedupe -> extract -> clean -> chunk -> embed -> index.
 * Each stage is a separate component and is timed individually; the timings are stored in
 * {@code ingestion_runs}. Duplicate content (same SHA-256) is detected and skipped.
 */
@Service
public class IngestionService {
    private static final Logger log = LoggerFactory.getLogger(IngestionService.class);

    private final Map<DocumentFormat, DocumentExtractor> extractors;
    private final TextCleaner cleaner;
    private final TextChunker chunker;
    private final ChunkEmbedder embedder;
    private final ChunkIndexer indexer;
    private final DocumentRepository documents;
    private final IngestionRunRepository runs;
    private final AuditService audit;
    private final TransactionTemplate tx;

    public IngestionService(List<DocumentExtractor> extractors, TextCleaner cleaner, TextChunker chunker,
                            ChunkEmbedder embedder, ChunkIndexer indexer, DocumentRepository documents,
                            IngestionRunRepository runs, AuditService audit, TransactionTemplate tx) {
        this.extractors = extractors.stream().collect(Collectors.toMap(DocumentExtractor::format, Function.identity()));
        this.cleaner = cleaner;
        this.chunker = chunker;
        this.embedder = embedder;
        this.indexer = indexer;
        this.documents = documents;
        this.runs = runs;
        this.audit = audit;
        this.tx = tx;
    }

    public IngestionResult ingest(String filename, byte[] content, String actor) {
        String runId = RunContext.currentRunId();
        Instant started = Instant.now();
        List<IngestionResult.StageTiming> stages = new ArrayList<>();
        DocumentFormat format = DocumentFormat.fromFilename(filename)
                .orElseThrow(() -> ApiException.badRequest("Unsupported file type", List.of("Supported: .pdf, .md")));
        if (content == null || content.length == 0) {
            throw ApiException.badRequest("Empty file", List.of());
        }
        try {
            String hash = timed(stages, "dedupe", () -> sha256(content), h -> "sha256=" + h.substring(0, 12));
            var existing = documents.findByContentHash(hash);
            String reindexNote = null;
            if (existing.isPresent() && !existing.get().getEmbeddingModel().equals(embedder.modelName())) {
                // same content, but embedded by a different model: vectors are not comparable, so re-embed
                reindexNote = "Re-embedded (previous model " + existing.get().getEmbeddingModel() + ")";
                KnowledgeDocument old = existing.get();
                tx.executeWithoutResult(st -> documents.delete(documents.findById(old.getId()).orElseThrow()));
                existing = java.util.Optional.empty();
            }
            if (existing.isPresent()) {
                String msg = "Duplicate of document " + existing.get().getId() + " (" + existing.get().getSourceFilename() + ")";
                saveRun(runId, filename, existing.get().getId(), "DUPLICATE", stages, msg, started);
                log.info("ingest_skipped_duplicate file={} documentId={}", filename, existing.get().getId());
                return new IngestionResult(filename, IngestionResult.Status.DUPLICATE, existing.get().getId(),
                        existing.get().getTitle(), existing.get().getPageCount(), existing.get().getChunkCount(), 0, stages, msg);
            }
            ExtractedDocument raw = timed(stages, "extract", () -> extractors.get(format).extract(content, filename),
                    d -> d.segments().size() + " segments, " + d.pageCount() + " pages");
            ExtractedDocument clean = timed(stages, "clean", () -> cleaner.clean(raw), d -> d.segments().size() + " segments");
            List<TextChunk> chunks = timed(stages, "chunk", () -> chunker.chunk(clean), c -> c.size() + " chunks");
            if (chunks.isEmpty()) {
                throw new IllegalArgumentException("No text could be extracted");
            }
            List<float[]> vectors = timed(stages, "embed", () -> embedder.embed(clean.title(), chunks),
                    v -> v.size() + " vectors via " + embedder.modelName());

            long start = System.nanoTime();
            KnowledgeDocument saved = tx.execute(status -> {
                KnowledgeDocument doc = documents.save(new KnowledgeDocument(clean.title(), filename, format, hash,
                        clean.version(), raw.pageCount()));
                doc.setChunkCount(chunks.size());
                doc.setEmbeddingModel(embedder.modelName());
                documents.flush();
                int suspicious = indexer.index(doc.getId(), chunks, vectors);
                stages.add(new IngestionResult.StageTiming("index", (System.nanoTime() - start) / 1_000_000,
                        chunks.size() + " rows, " + suspicious + " flagged suspicious"));
                return doc;
            });
            saveRun(runId, filename, saved.getId(), "INGESTED", stages, reindexNote, started);
            audit.record(actor, "DOCUMENT_INGESTED", "DOCUMENT", String.valueOf(saved.getId()),
                    Map.of("filename", filename, "chunks", chunks.size(), "version", clean.version()));
            log.info("ingest_completed file={} documentId={} chunks={}", filename, saved.getId(), chunks.size());
            return new IngestionResult(filename, IngestionResult.Status.INGESTED, saved.getId(), saved.getTitle(),
                    saved.getPageCount(), chunks.size(), countSuspicious(stages), stages, reindexNote);
        } catch (RuntimeException e) {
            if (e instanceof ApiException) {
                throw e;
            }
            log.warn("ingest_failed file={} error={}", filename, e.toString());
            saveRun(runId, filename, null, "FAILED", stages, e.getMessage(), started);
            return new IngestionResult(filename, IngestionResult.Status.FAILED, null, null, 0, 0, 0, stages, e.getMessage());
        }
    }

    private static int countSuspicious(List<IngestionResult.StageTiming> stages) {
        String detail = stages.get(stages.size() - 1).detail();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+) flagged").matcher(detail);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    private void saveRun(String runId, String filename, Long docId, String status,
                         List<IngestionResult.StageTiming> stages, String message, Instant started) {
        runs.save(new IngestionRun(runId, filename, docId, status, JsonSupport.toJson(stages), message, started));
    }

    private static <T> T timed(List<IngestionResult.StageTiming> stages, String name, Supplier<T> stage,
                               Function<T, String> describe) {
        long start = System.nanoTime();
        T result = stage.get();
        stages.add(new IngestionResult.StageTiming(name, (System.nanoTime() - start) / 1_000_000, describe.apply(result)));
        return result;
    }

    static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
