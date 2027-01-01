package com.rootlens.backend.investigation.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import lombok.Getter;
import lombok.Setter;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

@Getter
@Setter
@Component
@Validated
@ConfigurationProperties(
        prefix = "app.investigation.automation"
)
public class InvestigationAutomationProperties {

    private boolean enabled = false;

    @Min(1000)
    private long pollIntervalMs = 10000;

    @Min(0)
    private long initialDelayMs = 30000;

    @Min(1)
    @Max(10)
    private int maxConcurrent = 2;

    @Min(0)
    @Max(5)
    private int maxRetries = 3;

    @Min(10)
    private long retryDelaySeconds = 60;

    @Min(10000)
    private long recoveryIntervalMs = 60000;
}