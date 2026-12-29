package com.rootlens.backend.integration.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.hibernate.validator.constraints.URL;

public record LokiIntegrationRequest(

        @NotBlank(message = "Loki URL is required")
        @URL(message = "Invalid Loki URL")
        @Size(max = 2048)
        String baseUrl,

        @NotBlank(message = "Application label is required")
        @Size(max = 255)
        String application,

        @Size(max = 4096)
        String accessToken

) {
    @Override
    public String toString() {
        return "LokiIntegrationRequest[REDACTED]";
    }
}