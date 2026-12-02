package com.iti.bmcopilot.servicerequest;

import com.iti.bmcopilot.identity.CurrentUserService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/requests")
public class ServiceRequestController {
    private final ServiceRequestService service;
    private final CurrentUserService currentUser;

    public ServiceRequestController(ServiceRequestService service, CurrentUserService currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    @GetMapping("/categories")
    public List<RequestDtos.CategoryView> categories() {
        return service.categories();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RequestDtos.RequestView create(@Valid @RequestBody RequestDtos.CreateRequest dto) {
        return service.create(currentUser.require(), dto);
    }

    @GetMapping
    public List<RequestDtos.RequestView> mine() {
        return service.listMine(currentUser.require());
    }

    @GetMapping("/{id}")
    public RequestDtos.RequestView get(@PathVariable Long id) {
        return service.get(currentUser.require(), id);
    }

    @PutMapping("/{id}")
    public RequestDtos.RequestView update(@PathVariable Long id, @Valid @RequestBody RequestDtos.UpdateRequest dto) {
        return service.update(currentUser.require(), id, dto);
    }

    @PostMapping("/{id}/submit")
    public RequestDtos.RequestView submit(@PathVariable Long id) {
        return service.submit(currentUser.require(), id);
    }

    @GetMapping("/{id}/history")
    public List<RequestDtos.HistoryView> history(@PathVariable Long id) {
        return service.history(currentUser.require(), id);
    }
}
