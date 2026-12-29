package com.rootlens.backend.project.dto;

import com.rootlens.backend.project.enums.ProjectEnvironment;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.hibernate.validator.constraints.URL;

public record ProjectRequest(

        @NotBlank(message = "Project name is required")
        @Size(min = 2, max = 100,
                message = "Project name must be between 2 and 100 characters")
        String name,

        @Size(max = 1000,
                message = "Description cannot exceed 1000 characters")
        String description,

        @URL(message = "Invalid application URL")
        @Size(max = 2048,
                message = "Application URL cannot exceed 2048 characters")
        String applicationUrl,

        @NotNull(message = "Project environment is required")
        ProjectEnvironment environment

) {}