package com.rootlens.backend.agent.dto;

import com.rootlens.backend.agent.enums.ActionPriority;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record RecommendedAction(

        @NotBlank
        @Size(max = 200)
        String title,

        @NotBlank
        @Size(max = 2000)
        String description,

        @NotNull
        ActionPriority priority,

        @NotBlank
        @Size(max = 1000)
        String expectedOutcome,

        @NotBlank
        @Size(max = 1000)
        String risk

) {
}