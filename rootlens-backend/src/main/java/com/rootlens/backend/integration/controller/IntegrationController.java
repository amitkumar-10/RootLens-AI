package com.rootlens.backend.integration.controller;

import com.rootlens.backend.integration.dto.*;
import com.rootlens.backend.integration.service.GitHubIntegrationService;
import com.rootlens.backend.integration.service.JenkinsIntegrationService;
import com.rootlens.backend.integration.service.MonitoringIntegrationService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/integrations")
@RequiredArgsConstructor
public class IntegrationController {

    private final GitHubIntegrationService gitHubIntegrationService;
    private final JenkinsIntegrationService jenkinsIntegrationService;
    private final MonitoringIntegrationService monitoringIntegrationService;

    // 1. GitHub Integration
    @PutMapping("/github")
    public ResponseEntity<IntegrationResponse> connectGitHub(
            @PathVariable UUID projectId,
            @Valid @RequestBody GitHubIntegrationRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        return ResponseEntity.ok(
                gitHubIntegrationService.connectGitHub(
                        projectId,
                        userId,
                        request
                )
        );
    }

    // 2. Jenkins Integration
    @PutMapping("/jenkins")
    public ResponseEntity<IntegrationResponse> connectJenkins(
            @PathVariable UUID projectId,
            @Valid @RequestBody JenkinsIntegrationRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        return ResponseEntity.ok(
                jenkinsIntegrationService.connectJenkins(
                        projectId,
                        userId,
                        request
                )
        );
    }

    // 3. Prometheus Integration
    @PutMapping("/prometheus")
    public ResponseEntity<IntegrationResponse> connectPrometheus(
            @PathVariable UUID projectId,
            @Valid @RequestBody PrometheusIntegrationRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        return ResponseEntity.ok(
                monitoringIntegrationService.connectPrometheus(
                        projectId,
                        userId,
                        request
                )
        );
    }

    // 4. Loki Integration
    @PutMapping("/loki")
    public ResponseEntity<IntegrationResponse> connectLoki(
            @PathVariable UUID projectId,
            @Valid @RequestBody LokiIntegrationRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        return ResponseEntity.ok(
                monitoringIntegrationService.connectLoki(
                        projectId,
                        userId,
                        request
                )
        );
    }

    // 5. Grafana Integration
    @PutMapping("/grafana")
    public ResponseEntity<IntegrationResponse> connectGrafana(
            @PathVariable UUID projectId,
            @Valid @RequestBody GrafanaIntegrationRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        return ResponseEntity.ok(
                monitoringIntegrationService.connectGrafana(
                        projectId,
                        userId,
                        request
                )
        );
    }
}