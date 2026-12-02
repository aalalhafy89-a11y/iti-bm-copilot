package com.iti.bmcopilot.copilot;

import com.iti.bmcopilot.identity.CurrentUserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/copilot")
public class CopilotController {
    private final CopilotService copilot;
    private final CopilotInteractionRepository interactions;
    private final CurrentUserService currentUser;

    public CopilotController(CopilotService copilot, CopilotInteractionRepository interactions,
                             CurrentUserService currentUser) {
        this.copilot = copilot;
        this.interactions = interactions;
        this.currentUser = currentUser;
    }

    @PostMapping("/ask")
    public CopilotAnswer ask(@Valid @RequestBody AskRequest request) {
        return copilot.ask(currentUser.require().getUsername(), request.question(), Boolean.TRUE.equals(request.prepareRequest()));
    }

    /** The caller's own recent questions only. */
    @GetMapping("/history")
    public List<CopilotInteraction> history() {
        return interactions.findTop50ByUsernameOrderByIdDesc(currentUser.require().getUsername());
    }

    public record AskRequest(@NotBlank @Size(min = 3, max = 2000) String question, Boolean prepareRequest) {
    }
}
