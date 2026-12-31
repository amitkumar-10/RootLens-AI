package com.rootlens.backend.agent.dto;

import com.rootlens.backend.agent.enums.ConfidenceLevel;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record AiInvestigationReport(

        @NotBlank
        @Size(max = 2000)
        String summary,

        @NotBlank
        @Size(max = 3000)
        String probableRootCause,

        @NotNull
        ConfidenceLevel confidence,

        @NotBlank
        @Size(max = 2000)
        String confidenceReason,

        @NotNull
        @Size(max = 20)
        List<@NotBlank @Size(max = 200) String>
        affectedComponents,

        @NotBlank
        @Size(max = 2000)
        String impact,

        @NotNull
        @Size(max = 20)
        List<@NotNull @Valid InvestigationEvidence>
        evidence,

        @NotNull
        @Size(max = 10)
        List<@NotNull @Valid RecommendedAction>
        immediateActions,

        @NotNull
        @Size(max = 10)
        List<@NotNull @Valid RecommendedAction>
        preventiveActions,

        @NotNull
        @Size(max = 10)
        List<@NotBlank @Size(max = 1000) String>
        alternativeExplanations,

        @NotNull
        @Size(max = 10)
        List<@NotBlank @Size(max = 1000) String>
        missingEvidence

) {
}