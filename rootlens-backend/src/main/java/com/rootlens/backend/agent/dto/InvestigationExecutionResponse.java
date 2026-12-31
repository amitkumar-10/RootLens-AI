package com.rootlens.backend.agent.dto;

import com.rootlens.backend.incident.enums.InvestigationStatus;

import java.time.Instant;
import java.util.UUID;

public record InvestigationExecutionResponse(

        UUID incidentId,

        UUID projectId,

        InvestigationStatus investigationStatus,

        Instant investigationStartedAt,

        Instant investigationCompletedAt,

        long executionTimeMs,

        AiInvestigationReport report

) {
}