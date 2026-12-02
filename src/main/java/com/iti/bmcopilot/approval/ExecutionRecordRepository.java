package com.iti.bmcopilot.approval;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ExecutionRecordRepository extends JpaRepository<ExecutionRecord, Long> {
    boolean existsByRequestId(Long requestId);

    long countByRequestId(Long requestId);
}
