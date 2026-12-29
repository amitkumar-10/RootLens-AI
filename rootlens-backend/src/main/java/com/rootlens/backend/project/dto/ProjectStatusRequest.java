package com.rootlens.backend.project.dto;

import com.rootlens.backend.project.enums.ProjectStatus;

import jakarta.validation.constraints.NotNull;

public record ProjectStatusRequest(

        @NotNull(message = "Project status is required")
        ProjectStatus status

) {}