package com.iti.bmcopilot.copilot;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CopilotInteractionRepository extends JpaRepository<CopilotInteraction, Long> {
    List<CopilotInteraction> findTop50ByUsernameOrderByIdDesc(String username);
}
