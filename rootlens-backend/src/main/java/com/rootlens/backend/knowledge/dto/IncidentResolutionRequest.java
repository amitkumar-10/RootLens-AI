package com.rootlens.backend.knowledge.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record IncidentResolutionRequest(

        @NotBlank(message = "Root cause is required")
        @Size(min = 10, max = 3000)
        String rootCause,

        @NotBlank(message = "Resolution is required")
        @Size(min = 10, max = 5000)
        String resolution,

        @Size(max = 3000)
        String preventiveActions,

        @AssertTrue(
                message = "Resolution must be verified"
        )
        boolean verified

) {}