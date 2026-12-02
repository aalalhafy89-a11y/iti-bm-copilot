package com.iti.bmcopilot.knowledge;

import com.iti.bmcopilot.identity.CurrentUserService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

@RestController
public class KnowledgeController {
    private final DocumentRepository documents;
    private final IngestionRunRepository runs;
    private final IngestionService ingestion;
    private final CurrentUserService currentUser;

    public KnowledgeController(DocumentRepository documents, IngestionRunRepository runs,
                               IngestionService ingestion, CurrentUserService currentUser) {
        this.documents = documents;
        this.runs = runs;
        this.ingestion = ingestion;
        this.currentUser = currentUser;
    }

    /** Any authenticated employee can see which documents the copilot knows. */
    @GetMapping("/api/documents")
    public List<KnowledgeDocument> list() {
        return documents.findAll(org.springframework.data.domain.Sort.by("id"));
    }

    /** Supervisor-only upload (URL rule /api/admin/**). */
    @PostMapping("/api/admin/documents")
    public IngestionResult upload(@RequestParam("file") MultipartFile file) throws IOException {
        String name = file.getOriginalFilename() == null ? "upload" : file.getOriginalFilename()
                .replaceAll("[^A-Za-z0-9._\\- ]", "_");
        return ingestion.ingest(name, file.getBytes(), currentUser.require().getUsername());
    }

    @GetMapping("/api/admin/ingestion-runs")
    public List<IngestionRun> ingestionRuns() {
        return runs.findTop100ByOrderByIdDesc();
    }
}
