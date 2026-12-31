package com.rootlens.backend.knowledge.dto;

import com.rootlens.backend.knowledge.enums.DocumentSourceType;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record KnowledgeDocumentRequest(

        @NotBlank(message = "Document title is required")
        @Size(
                min = 3,
                max = 255,
                message = "Title must contain 3 to 255 characters"
        )
        String title,

        @NotNull(message = "Document source type is required")
        DocumentSourceType sourceType,

        @Size(
                max = 500,
                message = "Source name cannot exceed 500 characters"
        )
        String sourceName

) {}