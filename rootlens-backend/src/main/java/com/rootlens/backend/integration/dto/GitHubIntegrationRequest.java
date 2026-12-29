package com.rootlens.backend.integration.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record GitHubIntegrationRequest(

        @NotBlank(message = "Repository owner is required")
        @Size(max = 100)
        String owner,

        @NotBlank(message = "Repository name is required")
        @Size(max = 100)
        String repository,

        @NotBlank(message = "Branch name is required")
        @Size(max = 255)
        String branch,

        @NotBlank(message = "GitHub access token is required")
        @Size(max = 4096)
        String accessToken

) {
    @Override
    public String toString() {
        return "GitHubIntegrationRequest[REDACTED]";
    }
}