package com.rootlens.backend.webhook.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.Map;

@JsonIgnoreProperties(ignoreUnknown = true)
public record GrafanaAlert(

        @NotBlank(message = "Alert status is required")
        @Pattern(
                regexp = "firing|resolved",
                message = "Invalid alert status"
        )
        String status,

        @NotNull(message = "Alert labels are required")
        Map<String, String> labels,

        Map<String, String> annotations,

        @NotNull(message = "Alert start time is required")
        Instant startsAt,

        Instant endsAt,

        @NotBlank(message = "Fingerprint is required")
        @Size(max = 255)
        String fingerprint,

        @JsonProperty("generatorURL")
        @Size(max = 2048)
        String generatorUrl,

        @JsonProperty("dashboardURL")
        @Size(max = 2048)
        String dashboardUrl,

        @JsonProperty("panelURL")
        String panelUrl,

        @JsonProperty("silenceURL")
        String silenceUrl,

        Map<String, Object> values

) {

    // Check whether alert is currently firing
    public boolean isFiring() {
        return "firing".equalsIgnoreCase(status);
    }

    // Check whether alert is resolved
    public boolean isResolved() {
        return "resolved".equalsIgnoreCase(status);
    }

    // Extract alert name
    public String alertName() {

        return labels == null
                ? "Unknown Alert"
                : labels.getOrDefault(
                "alertname",
                "Unknown Alert"
        );
    }

    // Extract severity
    public String severity() {

        return labels == null
                ? "unknown"
                : labels.getOrDefault(
                "severity",
                "unknown"
        );
    }

    // Extract application name
    public String applicationName() {

        return labels == null
                ? "unknown"
                : labels.getOrDefault(
                "application",
                "unknown"
        );
    }

    // Extract alert summary
    public String summary() {

        return annotations == null
                ? alertName()
                : annotations.getOrDefault(
                "summary",
                alertName()
        );
    }

    // Extract alert description
    public String description() {

        return annotations == null
                ? null
                : annotations.get("description");
    }

    // Return actual recovery time
    public Instant recoveryTime() {

        if (!isResolved() || endsAt == null) {
            return null;
        }

        if (endsAt.equals(
                Instant.parse("0001-01-01T00:00:00Z"))) {
            return null;
        }

        return endsAt;
    }
}