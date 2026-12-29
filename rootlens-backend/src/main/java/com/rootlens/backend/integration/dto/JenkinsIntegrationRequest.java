package com.rootlens.backend.integration.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.hibernate.validator.constraints.URL;

public record JenkinsIntegrationRequest(

        @NotBlank(message = "Jenkins URL is required")
        @URL(message = "Invalid Jenkins URL")
        @Size(max = 2048)
        String baseUrl,

        @NotBlank(message = "Jenkins username is required")
        @Size(max = 255)
        String username,

        @NotBlank(message = "Jenkins API token is required")
        @Size(max = 4096)
        String apiToken,

        @NotBlank(message = "Jenkins job name is required")
        @Size(max = 255)
        String jobName

) {
    @Override
    public String toString() {
        return "JenkinsIntegrationRequest[REDACTED]";
    }
}