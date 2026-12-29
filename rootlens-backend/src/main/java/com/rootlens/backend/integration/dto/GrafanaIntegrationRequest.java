package com.rootlens.backend.integration.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.hibernate.validator.constraints.URL;

public record GrafanaIntegrationRequest(

        @NotBlank(message = "Grafana URL is required")
        @URL(message = "Invalid Grafana URL")
        @Size(max = 2048)
        String baseUrl,

        @NotBlank(message = "Dashboard UID is required")
        @Size(max = 255)
        String dashboardUid,

        @Size(max = 4096)
        String accessToken

) {
    @Override
    public String toString() {
        return "GrafanaIntegrationRequest[REDACTED]";
    }
}