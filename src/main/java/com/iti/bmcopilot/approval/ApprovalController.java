package com.iti.bmcopilot.approval;

import com.iti.bmcopilot.identity.CurrentUserService;
import com.iti.bmcopilot.servicerequest.RequestDtos;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Supervisor endpoints. Protected by the /api/approvals/** URL rule and by @PreAuthorize on the service. */
@RestController
@RequestMapping("/api/approvals")
public class ApprovalController {
    private final ApprovalService approvals;
    private final CurrentUserService currentUser;

    public ApprovalController(ApprovalService approvals, CurrentUserService currentUser) {
        this.approvals = approvals;
        this.currentUser = currentUser;
    }

    @GetMapping("/queue")
    public List<RequestDtos.RequestView> queue() {
        return approvals.queue();
    }

    @GetMapping("/requests")
    public List<RequestDtos.RequestView> all() {
        return approvals.all();
    }

    @GetMapping("/{id}")
    public ApprovalService.ReviewView review(@PathVariable Long id) {
        return approvals.review(id);
    }

    @PostMapping("/{id}/approve")
    public RequestDtos.RequestView approve(@PathVariable Long id,
                                           @Valid @RequestBody(required = false) ApprovalDtos.ApproveRequest dto) {
        return approvals.approve(currentUser.require(), id, dto == null ? new ApprovalDtos.ApproveRequest(null, true) : dto);
    }

    @PostMapping("/{id}/reject")
    public RequestDtos.RequestView reject(@PathVariable Long id, @Valid @RequestBody ApprovalDtos.RejectRequest dto) {
        return approvals.reject(currentUser.require(), id, dto);
    }

    @PostMapping("/{id}/edit-approve")
    public RequestDtos.RequestView editAndApprove(@PathVariable Long id,
                                                  @Valid @RequestBody ApprovalDtos.EditAndApproveRequest dto) {
        return approvals.editAndApprove(currentUser.require(), id, dto);
    }

    @PostMapping("/{id}/execute")
    public RequestDtos.RequestView execute(@PathVariable Long id) {
        return approvals.execute(currentUser.require(), id);
    }
}
