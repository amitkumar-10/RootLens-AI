package com.rootlens.backend.approval.dto;

import java.time.Instant;
import java.util.UUID;

public record ActionReview(UUID id, UUID incidentId, Instant reportCompletedAt,
        String category, int position, String title, String description, String priority,
        String expectedOutcome, String risk, String state, Instant createdAt,
        Instant decidedAt, UUID decidedBy, String reason) {}
