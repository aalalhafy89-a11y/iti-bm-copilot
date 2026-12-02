package com.iti.bmcopilot.servicerequest;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RequestHistoryRepository extends JpaRepository<RequestHistoryEntry, Long> {
    List<RequestHistoryEntry> findByRequestIdOrderByIdAsc(Long requestId);
}
