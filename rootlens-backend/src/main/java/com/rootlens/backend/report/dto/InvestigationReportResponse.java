package com.rootlens.backend.report.dto;

import com.rootlens.backend.agent.dto.AiInvestigationReport;
import com.rootlens.backend.incident.enums.AlertSource;
import com.rootlens.backend.incident.enums.IncidentSeverity;
import com.rootlens.backend.incident.enums.IncidentStatus;
import com.rootlens.backend.incident.enums.InvestigationStatus;

import java.time.Instant;
import java.util.UUID;

public record InvestigationReportResponse(

        UUID incidentId,

        UUID projectId,

        String title,

        String description,

        String serviceName,

        AlertSource source,

        IncidentSeverity severity,

        IncidentStatus incidentStatus,

        InvestigationStatus investigationStatus,

        Instant incidentStartedAt,

        Instant investigationStartedAt,

        Instant investigationCompletedAt,

        long executionTimeMs,

        int retryCount,

        AiInvestigationReport report

) {}