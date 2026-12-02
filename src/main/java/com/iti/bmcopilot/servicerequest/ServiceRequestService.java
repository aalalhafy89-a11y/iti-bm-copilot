package com.iti.bmcopilot.servicerequest;

import com.iti.bmcopilot.audit.AuditService;
import com.iti.bmcopilot.common.ApiException;
import com.iti.bmcopilot.identity.AppUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Employee-side request operations. Ownership is always checked against the authenticated user:
 * an employee can only read, edit or submit their own requests; supervisors can read all.
 * Other users' requests are reported as "not found" so that request ids cannot be probed.
 */
@Service
public class ServiceRequestService {
    private final ServiceRequestRepository requests;
    private final RequestValidator validator;
    private final RequestHistoryService history;
    private final RequestHistoryRepository historyRepository;
    private final AuditService audit;
    private final RequestViews views;

    public ServiceRequestService(ServiceRequestRepository requests, RequestValidator validator,
                                 RequestHistoryService history, RequestHistoryRepository historyRepository,
                                 AuditService audit, RequestViews views) {
        this.requests = requests;
        this.validator = validator;
        this.history = history;
        this.historyRepository = historyRepository;
        this.audit = audit;
        this.views = views;
    }

    @Transactional
    public RequestDtos.RequestView create(AppUser user, RequestDtos.CreateRequest dto) {
        Map<String, String> details = clean(dto.details());
        List<String> errors = validator.validate(dto.category(), dto.title(), details, false);
        if (!errors.isEmpty()) {
            throw ApiException.badRequest("Invalid service request", errors);
        }
        ServiceRequest r = requests.save(new ServiceRequest(dto.category(), dto.title().strip(), details, user, dto.copilotRunId()));
        r.assignReference();
        history.record(r, user, "CREATED", null, RequestStatus.DRAFT, details, null);
        audit.record(user.getUsername(), "REQUEST_CREATED", "SERVICE_REQUEST", String.valueOf(r.getId()),
                Map.of("reference", r.getReference(), "category", r.getCategory().name()));
        return views.of(r);
    }

    @Transactional
    public RequestDtos.RequestView update(AppUser user, Long id, RequestDtos.UpdateRequest dto) {
        ServiceRequest r = requireOwned(user, id);
        if (r.getStatus() != RequestStatus.DRAFT) {
            throw ApiException.conflict("Only DRAFT requests can be edited by the employee (current: " + r.getStatus() + ")");
        }
        Map<String, String> details = clean(dto.details());
        List<String> errors = validator.validate(r.getCategory(), dto.title(), details, false);
        if (!errors.isEmpty()) {
            throw ApiException.badRequest("Invalid service request", errors);
        }
        var diff = RequestHistoryService.diff(r.getTitle(), r.detailsMap(), dto.title().strip(), details);
        r.updateContent(dto.title().strip(), details);
        history.record(r, user, "EDITED", RequestStatus.DRAFT, RequestStatus.DRAFT, diff, null);
        return views.of(r);
    }

    @Transactional
    public RequestDtos.RequestView submit(AppUser user, Long id) {
        ServiceRequest r = requireOwned(user, id);
        if (r.getStatus() != RequestStatus.DRAFT) {
            throw ApiException.conflict("Request " + r.getReference() + " was already submitted (status " + r.getStatus() + ")");
        }
        List<String> errors = validator.validate(r.getCategory(), r.getTitle(), r.detailsMap(), true);
        if (!errors.isEmpty()) {
            throw ApiException.badRequest("Request is incomplete or invalid and cannot be submitted", errors);
        }
        r.transitionTo(RequestStatus.PENDING_APPROVAL);
        history.record(r, user, "SUBMITTED", RequestStatus.DRAFT, RequestStatus.PENDING_APPROVAL, null, null);
        audit.record(user.getUsername(), "REQUEST_SUBMITTED", "SERVICE_REQUEST", String.valueOf(r.getId()),
                Map.of("reference", r.getReference()));
        return views.of(r);
    }

    @Transactional(readOnly = true)
    public List<RequestDtos.RequestView> listMine(AppUser user) {
        return requests.findByRequesterOrderByIdDesc(user).stream().map(views::of).toList();
    }

    @Transactional(readOnly = true)
    public RequestDtos.RequestView get(AppUser user, Long id) {
        return views.of(requireReadable(user, id));
    }

    @Transactional(readOnly = true)
    public List<RequestDtos.HistoryView> history(AppUser user, Long id) {
        ServiceRequest r = requireReadable(user, id);
        return historyRepository.findByRequestIdOrderByIdAsc(r.getId()).stream().map(RequestDtos.HistoryView::of).toList();
    }

    public List<RequestDtos.CategoryView> categories() {
        return Arrays.stream(RequestCategory.values())
                .map(c -> new RequestDtos.CategoryView(c, c.label(), c.fields()))
                .toList();
    }

    ServiceRequest requireReadable(AppUser user, Long id) {
        ServiceRequest r = requests.findById(id).orElseThrow(() -> ApiException.notFound("Request not found"));
        if (!r.isOwnedBy(user) && !user.isSupervisor()) {
            audit.recordDenied(user.getUsername(), "ACCESS_DENIED", "SERVICE_REQUEST", String.valueOf(id), Map.of("operation", "read"));
            throw ApiException.notFound("Request not found");
        }
        return r;
    }

    private ServiceRequest requireOwned(AppUser user, Long id) {
        ServiceRequest r = requests.findById(id).orElseThrow(() -> ApiException.notFound("Request not found"));
        if (!r.isOwnedBy(user)) {
            audit.recordDenied(user.getUsername(), "ACCESS_DENIED", "SERVICE_REQUEST", String.valueOf(id), Map.of("operation", "modify"));
            throw ApiException.notFound("Request not found");
        }
        return r;
    }

    static Map<String, String> clean(Map<String, String> details) {
        Map<String, String> out = new LinkedHashMap<>();
        if (details != null) {
            details.forEach((k, v) -> {
                if (k != null && v != null && !v.isBlank()) {
                    out.put(k.strip(), v.strip());
                }
            });
        }
        return out;
    }
}
