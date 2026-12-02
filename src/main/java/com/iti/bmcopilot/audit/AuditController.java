package com.iti.bmcopilot.audit;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Supervisor-only audit and AI usage queries (secured by URL rule /api/audit/**). */
@RestController
@RequestMapping("/api/audit")
public class AuditController {
    private final AuditEventRepository events;
    private final AiUsageRepository usage;

    public AuditController(AuditEventRepository events, AiUsageRepository usage) {
        this.events = events;
        this.usage = usage;
    }

    @GetMapping("/events")
    public List<AuditEvent> events(@RequestParam(required = false) String entityType,
                                   @RequestParam(required = false) String entityId,
                                   @RequestParam(required = false) String runId) {
        if (runId != null) {
            return events.findByRunIdOrderByIdAsc(runId);
        }
        if (entityType != null && entityId != null) {
            return events.findByEntityTypeAndEntityIdOrderByIdAsc(entityType, entityId);
        }
        return events.findTop100ByOrderByIdDesc();
    }

    @GetMapping("/ai-usage")
    public List<AiUsageRecord> aiUsage(@RequestParam(required = false) String runId) {
        return runId != null ? usage.findByRunIdOrderByIdAsc(runId) : usage.findTop200ByOrderByIdDesc();
    }

    @GetMapping("/ai-usage/summary")
    public List<AiUsageSummary> summary() {
        return usage.summarizeByComponent();
    }
}
