package com.rootlens.backend.approval.dto;

import java.time.Instant;
import java.util.UUID;

public record ApprovalEvent(long eventId, UUID approvalId, String actionTitle,
        String eventType, UUID actorId, String reason, Instant occurredAt,
        Instant recordedAt, String origin) {}
