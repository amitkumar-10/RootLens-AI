package com.rootlens.backend.agent.dto;

import com.rootlens.backend.agent.enums.EvidenceSource;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record InvestigationEvidence(

        @NotNull
        EvidenceSource source,

        @NotBlank
        @Size(max = 100)
        String toolName,

        @NotBlank
        @Size(max = 1500)
        String observation,

        @NotBlank
        @Size(max = 1500)
        String significance

) {
}