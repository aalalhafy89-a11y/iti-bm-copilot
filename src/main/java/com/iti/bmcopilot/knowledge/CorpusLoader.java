package com.iti.bmcopilot.knowledge;

import com.iti.bmcopilot.common.RunContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/** Ingests every .pdf/.md file of the corpus directory at start-up (duplicates are skipped). */
@Component
@Order(2)
public class CorpusLoader implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(CorpusLoader.class);
    private final KnowledgeProperties props;
    private final IngestionService ingestion;

    public CorpusLoader(KnowledgeProperties props, IngestionService ingestion) {
        this.props = props;
        this.ingestion = ingestion;
    }

    @Override
    public void run(ApplicationArguments args) throws IOException {
        if (!props.ingestOnStartup()) {
            return;
        }
        Path dir = Path.of(props.corpusDir());
        if (!Files.isDirectory(dir)) {
            log.warn("Corpus directory {} not found; skipping start-up ingestion", dir.toAbsolutePath());
            return;
        }
        loadAll(dir);
    }

    public List<IngestionResult> loadAll(Path dir) throws IOException {
        List<Path> files;
        try (Stream<Path> s = Files.list(dir)) {
            files = s.filter(p -> DocumentFormat.fromFilename(p.getFileName().toString()).isPresent()).sorted().toList();
        }
        MDC.put(RunContext.MDC_KEY, "startup-ingest-" + RunContext.newRunId().substring(0, 8));
        try {
            List<IngestionResult> results = new java.util.ArrayList<>();
            for (Path f : files) {
                IngestionResult r = ingestion.ingest(f.getFileName().toString(), Files.readAllBytes(f), "system");
                results.add(r);
            }
            long ingested = results.stream().filter(r -> r.status() == IngestionResult.Status.INGESTED).count();
            log.info("Corpus load complete: {} files, {} newly ingested", files.size(), ingested);
            return results;
        } finally {
            MDC.remove(RunContext.MDC_KEY);
        }
    }
}
