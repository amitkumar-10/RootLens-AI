package com.rootlens.backend.rag.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SemanticSearchRequest(

        @NotBlank(message = "Search query is required")
        @Size(
                min = 3,
                max = 4000,
                message = "Query must contain 3 to 4000 characters"
        )
        String query,

        @Min(value = 1, message = "TopK must be at least 1")
        @Max(value = 10, message = "TopK cannot exceed 10")
        Integer topK

) {}