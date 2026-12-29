package com.rootlens.backend.incident.dto;

import com.rootlens.backend.incident.enums.AlertSource;
import com.rootlens.backend.incident.enums.IncidentSeverity;
import com.rootlens.backend.incident.enums.IncidentStatus;
import com.rootlens.backend.incident.enums.InvestigationStatus;

import java.time.Instant;
import java.util.UUID;

public record IncidentResponse(

        UUID id,
        UUID projectId,

        String title,
        String description,
        String serviceName,

        AlertSource source,
        IncidentSeverity severity,
        IncidentStatus status,
        InvestigationStatus investigationStatus,

        String investigationError,

        String generatorUrl,
        String dashboardUrl,

        long notificationCount,

        Instant startedAt,
        Instant lastReceivedAt,
        Instant recoveredAt,
        Instant resolvedAt,

        Instant investigationStartedAt,
        Instant investigationCompletedAt,

        Instant createdAt,
        Instant updatedAt

) {
}