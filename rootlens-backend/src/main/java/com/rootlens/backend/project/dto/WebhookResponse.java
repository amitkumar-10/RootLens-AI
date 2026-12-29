package com.rootlens.backend.project.dto;

import java.time.Instant;
import java.util.UUID;

public record WebhookResponse(

        UUID projectId,
        String webhookUrl,
        String webhookSecret,
        boolean configured,
        Instant updatedAt

) {

    @Override
    public String toString() {
        return "WebhookResponse[REDACTED]";
    }
}