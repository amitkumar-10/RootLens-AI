package com.rootlens.backend.integration.dto;

import com.rootlens.backend.integration.enums.IntegrationStatus;
import com.rootlens.backend.integration.enums.IntegrationType;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record IntegrationResponse(

        UUID id,
        UUID projectId,
        IntegrationType type,
        IntegrationStatus status,
        String baseUrl,
        Map<String, String> configuration,
        boolean hasCredentials,
        Instant lastVerifiedAt,
        String lastError,
        Instant createdAt,
        Instant updatedAt

) {}