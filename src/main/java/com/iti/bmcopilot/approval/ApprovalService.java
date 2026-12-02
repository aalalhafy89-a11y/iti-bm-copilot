package com.iti.bmcopilot.approval;

import com.iti.bmcopilot.audit.AuditService;
import com.iti.bmcopilot.common.ApiException;
import com.iti.bmcopilot.identity.AppUser;
import com.iti.bmcopilot.servicerequest.RequestDtos;
import com.iti.bmcopilot.servicerequest.RequestHistoryService;
import com.iti.bmcopilot.servicerequest.RequestStatus;
import com.iti.bmcopilot.servicerequest.RequestValidator;
import com.iti.bmcopilot.servicerequest.RequestViews;
import com.iti.bmcopilot.servicerequest.ServiceRequest;
import com.iti.bmcopilot.servicerequest.ServiceRequestRepository;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Supervisor review and simulated execution.
 * <ul>
 *   <li>{@code @PreAuthorize} enforces the SUPERVISOR role even if the URL rule were removed.</li>
 *   <li>A supervisor cannot decide on their own request (separation of duties).</li>
 *   <li>Decisions and execution take a row lock and check the state machine, so a request
 *       can be decided once and executed once; the execution_records UNIQUE constraint is a
 *       final database-level guard.</li>
 * </ul>
 */
@Service
@PreAuthorize("hasRole('SUPERVISOR')")
public class ApprovalService {
    private final ServiceRequestRepository requests;
    private final RequestValidator validator;
    private final RequestHistoryService history;
    private final ExecutionRecordRepository executions;
    private final SimulatedActionExecutor executor;
    private final AuditService audit;
    private final RequestViews views;

    public ApprovalService(ServiceRequestRepository requests, RequestValidator validator, RequestHistoryService history,
                           ExecutionRecordRepository executions, SimulatedActionExecutor executor, AuditService audit,
                           RequestViews views) {
        this.requests = requests;
        this.validator = validator;
        this.history = history;
        this.executions = executions;
        this.executor = executor;
        this.audit = audit;
        this.views = views;
    }

    @Transactional(readOnly = true)
    public List<RequestDtos.RequestView> queue() {
        return requests.findByStatusOrderBySubmittedAtAsc(RequestStatus.PENDING_APPROVAL).stream().map(views::of).toList();
    }

    @Transactional(readOnly = true)
    public List<RequestDtos.RequestView> all() {
        return requests.findAllByOrderByIdDesc().stream().map(views::of).toList();
    }

    @Transactional(readOnly = true)
    public ReviewView review(Long id) {
        ServiceRequest r = requests.findById(id).orElseThrow(() -> ApiException.notFound("Request not found"));
        List<String> validation = validator.validate(r.getCategory(), r.getTitle(), r.detailsMap(), true);
        return new ReviewView(views.of(r), validation.isEmpty(), validation);
    }

    @Transactional
    public RequestDtos.RequestView approve(AppUser supervisor, Long id, ApprovalDtos.ApproveRequest dto) {
        ServiceRequest r = lockPending(supervisor, id);
        List<String> errors = validator.validate(r.getCategory(), r.getTitle(), r.detailsMap(), true);
        if (!errors.isEmpty()) {
            throw ApiException.badRequest("Request fails validation; reject it or edit and approve", errors);
        }
        r.transitionTo(RequestStatus.APPROVED);
        r.recordDecision(supervisor, "APPROVED", dto.comment());
        history.record(r, supervisor, "APPROVED", RequestStatus.PENDING_APPROVAL, RequestStatus.APPROVED, null, dto.comment());
        audit.record(supervisor.getUsername(), "REQUEST_APPROVED", "SERVICE_REQUEST", String.valueOf(id),
                details("reference", r.getReference(), "comment", dto.comment()));
        if (dto.shouldExecute()) {
            doExecute(supervisor, r);
        }
        return views.of(r);
    }

    @Transactional
    public RequestDtos.RequestView reject(AppUser supervisor, Long id, ApprovalDtos.RejectRequest dto) {
        ServiceRequest r = lockPending(supervisor, id);
        r.transitionTo(RequestStatus.REJECTED);
        r.recordDecision(supervisor, "REJECTED", dto.reason());
        history.record(r, supervisor, "REJECTED", RequestStatus.PENDING_APPROVAL, RequestStatus.REJECTED, null, dto.reason());
        audit.record(supervisor.getUsername(), "REQUEST_REJECTED", "SERVICE_REQUEST", String.valueOf(id),
                details("reference", r.getReference(), "reason", dto.reason()));
        return views.of(r);
    }

    @Transactional
    public RequestDtos.RequestView editAndApprove(AppUser supervisor, Long id, ApprovalDtos.EditAndApproveRequest dto) {
        ServiceRequest r = lockPending(supervisor, id);
        Map<String, String> newDetails = new LinkedHashMap<>();
        dto.details().forEach((k, v) -> {
            if (v != null && !v.isBlank()) {
                newDetails.put(k.strip(), v.strip());
            }
        });
        List<String> errors = validator.validate(r.getCategory(), dto.title(), newDetails, true);
        if (!errors.isEmpty()) {
            throw ApiException.badRequest("Edited request is invalid", errors);
        }
        var diff = RequestHistoryService.diff(r.getTitle(), r.detailsMap(), dto.title().strip(), newDetails);
        r.updateContent(dto.title().strip(), newDetails);
        r.transitionTo(RequestStatus.APPROVED);
        r.recordDecision(supervisor, "EDITED_AND_APPROVED", dto.comment());
        history.record(r, supervisor, "EDITED_AND_APPROVED", RequestStatus.PENDING_APPROVAL, RequestStatus.APPROVED,
                diff, dto.comment());
        audit.record(supervisor.getUsername(), "REQUEST_EDITED_AND_APPROVED", "SERVICE_REQUEST", String.valueOf(id),
                details("reference", r.getReference(), "changes", diff, "comment", dto.comment()));
        if (dto.shouldExecute()) {
            doExecute(supervisor, r);
        }
        return views.of(r);
    }

    @Transactional
    public RequestDtos.RequestView execute(AppUser supervisor, Long id) {
        ServiceRequest r = requests.findByIdForUpdate(id).orElseThrow(() -> ApiException.notFound("Request not found"));
        doExecute(supervisor, r);
        return views.of(r);
    }

    private void doExecute(AppUser supervisor, ServiceRequest r) {
        if (r.getStatus() == RequestStatus.EXECUTED || executions.existsByRequestId(r.getId())) {
            audit.recordDenied(supervisor.getUsername(), "DUPLICATE_EXECUTION_BLOCKED", "SERVICE_REQUEST",
                    String.valueOf(r.getId()), details("reference", r.getReference()));
            throw ApiException.conflict("Request " + r.getReference() + " has already been executed");
        }
        if (r.getStatus() != RequestStatus.APPROVED) {
            throw ApiException.conflict("Request " + r.getReference() + " must be APPROVED before execution (current: " + r.getStatus() + ")");
        }
        SimulatedActionExecutor.Outcome outcome = executor.execute(r);
        executions.saveAndFlush(new ExecutionRecord(r.getId(), supervisor.getId(), outcome.reference(), outcome.message()));
        r.transitionTo(RequestStatus.EXECUTED);
        r.recordExecution(outcome.message());
        history.record(r, supervisor, "EXECUTED", RequestStatus.APPROVED, RequestStatus.EXECUTED,
                Map.of("simulatedReference", outcome.reference()), outcome.message());
        audit.record(supervisor.getUsername(), "REQUEST_EXECUTED", "SERVICE_REQUEST", String.valueOf(r.getId()),
                details("reference", r.getReference(), "simulatedReference", outcome.reference()));
    }

    private ServiceRequest lockPending(AppUser supervisor, Long id) {
        ServiceRequest r = requests.findByIdForUpdate(id).orElseThrow(() -> ApiException.notFound("Request not found"));
        if (r.isOwnedBy(supervisor)) {
            audit.recordDenied(supervisor.getUsername(), "SELF_APPROVAL_BLOCKED", "SERVICE_REQUEST", String.valueOf(id), Map.of());
            throw ApiException.forbidden("Supervisors cannot decide on their own requests");
        }
        if (r.getStatus() != RequestStatus.PENDING_APPROVAL) {
            throw ApiException.conflict("Request " + r.getReference() + " is not pending approval (current: " + r.getStatus() + ")");
        }
        return r;
    }

    private static Map<String, Object> details(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            if (kv[i + 1] != null) {
                m.put(String.valueOf(kv[i]), kv[i + 1]);
            }
        }
        return m;
    }

    public record ReviewView(RequestDtos.RequestView request, boolean valid, List<String> validationErrors) {
    }
}
