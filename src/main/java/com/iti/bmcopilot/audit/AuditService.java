package com.iti.bmcopilot.audit;

import com.iti.bmcopilot.common.JsonSupport;
import com.iti.bmcopilot.common.RunContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

/** Append-only audit trail for consequential actions (logins, decisions, executions, ingestion). */
@Service
public class AuditService {
    private static final Logger log = LoggerFactory.getLogger(AuditService.class);
    private final AuditEventRepository repository;

    public AuditService(AuditEventRepository repository) {
        this.repository = repository;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void record(String actor, String action, String entityType, String entityId, Map<String, ?> details) {
        String runId = RunContext.currentRunId();
        repository.save(new AuditEvent(runId, actor == null ? "anonymous" : truncate(actor, 50), action,
                entityType, entityId, JsonSupport.toJson(details)));
        log.info("audit action={} actor={} entity={}:{}", action, actor, entityType, entityId);
    }

    /**
     * Records a denied or blocked attempt in its own transaction, so the record survives even
     * though the surrounding operation is rolled back.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordDenied(String actor, String action, String entityType, String entityId, Map<String, ?> details) {
        String runId = RunContext.currentRunId();
        repository.save(new AuditEvent(runId, actor == null ? "anonymous" : truncate(actor, 50), action,
                entityType, entityId, JsonSupport.toJson(details)));
        log.warn("audit_denied action={} actor={} entity={}:{}", action, actor, entityType, entityId);
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
}
