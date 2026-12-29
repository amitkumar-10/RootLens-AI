package com.rootlens.backend.integration.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.hibernate.validator.constraints.URL;

public record PrometheusIntegrationRequest(

        @NotBlank(message = "Prometheus URL is required")
        @URL(message = "Invalid Prometheus URL")
        @Size(max = 2048)
        String baseUrl,

        @NotBlank(message = "Job name is required")
        @Size(max = 255)
        String job,

        @Size(max = 4096)
        String accessToken

) {
    @Override
    public String toString() {
        return "PrometheusIntegrationRequest[REDACTED]";
    }
}