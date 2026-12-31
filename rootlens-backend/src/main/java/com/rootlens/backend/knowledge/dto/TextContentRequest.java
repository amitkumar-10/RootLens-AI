package com.rootlens.backend.knowledge.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record TextContentRequest(

        @NotBlank(message = "Content is required")
        @Size(
                max = 200000,
                message = "Content exceeds maximum allowed length"
        )
        String content

) {}