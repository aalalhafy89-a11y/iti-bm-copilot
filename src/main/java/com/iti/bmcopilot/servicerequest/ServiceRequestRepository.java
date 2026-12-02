package com.iti.bmcopilot.servicerequest;

import com.iti.bmcopilot.identity.AppUser;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface ServiceRequestRepository extends JpaRepository<ServiceRequest, Long> {
    List<ServiceRequest> findByRequesterOrderByIdDesc(AppUser requester);

    List<ServiceRequest> findByStatusOrderBySubmittedAtAsc(RequestStatus status);

    List<ServiceRequest> findAllByOrderByIdDesc();

    /** Row lock used by decisions and execution so concurrent attempts are serialised. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from ServiceRequest r where r.id = :id")
    Optional<ServiceRequest> findByIdForUpdate(Long id);
}
