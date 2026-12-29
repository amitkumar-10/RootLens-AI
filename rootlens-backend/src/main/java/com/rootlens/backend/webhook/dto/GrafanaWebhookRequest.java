package com.rootlens.backend.webhook.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.util.List;
import java.util.Map;

@JsonIgnoreProperties(ignoreUnknown = true)
public record GrafanaWebhookRequest(

        String receiver,

        @NotBlank(message = "Webhook status is required")
        @Pattern(
                regexp = "firing|resolved",
                message = "Invalid webhook status"
        )
        String status,

        Long orgId,

        @NotEmpty(message = "At least one alert is required")
        List<@NotNull @Valid GrafanaAlert> alerts,

        Map<String, String> groupLabels,

        Map<String, String> commonLabels,

        Map<String, String> commonAnnotations,

        @JsonProperty("externalURL")
        String externalUrl,

        String version,

        String groupKey,

        Integer truncatedAlerts,

        String state,

        String title,

        String message

) {}