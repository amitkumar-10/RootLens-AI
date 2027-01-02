package com.rootlens.backend.report.dto;

import com.rootlens.backend.agent.enums.ConfidenceLevel;
import com.rootlens.backend.incident.enums.IncidentSeverity;
import com.rootlens.backend.incident.enums.IncidentStatus;

import java.time.Instant;
import java.util.UUID;

public record ReportHistoryItem(

        UUID incidentId,

        UUID projectId,

        String title,

        String serviceName,

        IncidentSeverity severity,

        IncidentStatus incidentStatus,

        ConfidenceLevel confidence,

        String summary,

        String probableRootCause,

        long executionTimeMs,

        int retryCount,

        Instant incidentStartedAt,

        Instant investigationCompletedAt

) {}