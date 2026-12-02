package com.iti.bmcopilot.audit;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AuditEventRepository extends JpaRepository<AuditEvent, Long> {
    List<AuditEvent> findByEntityTypeAndEntityIdOrderByIdAsc(String entityType, String entityId);

    List<AuditEvent> findByRunIdOrderByIdAsc(String runId);

    List<AuditEvent> findTop100ByOrderByIdDesc();
}
