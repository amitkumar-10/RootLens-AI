package com.rootlens.backend.webhook.dto;

import java.time.Instant;
import java.util.UUID;

public record WebhookResponse(
        UUID projectId,
        String message,
        int receivedAlerts,
        Instant receivedAt
) {}