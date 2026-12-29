package com.rootlens.backend.project.dto;

import com.rootlens.backend.project.enums.ProjectEnvironment;
import com.rootlens.backend.project.enums.ProjectStatus;

import java.time.Instant;
import java.util.UUID;

public record ProjectResponse(
        UUID id,
        String name,
        String description,
        String applicationUrl,
        ProjectEnvironment environment,
        ProjectStatus status,
        UUID ownerId,
        Instant createdAt,
        Instant updatedAt
) {}