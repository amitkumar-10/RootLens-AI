package com.rootlens.backend.integration.service;

import com.rootlens.backend.integration.dto.GrafanaIntegrationRequest;
import com.rootlens.backend.integration.dto.IntegrationResponse;
import com.rootlens.backend.integration.dto.LokiIntegrationRequest;
import com.rootlens.backend.integration.dto.PrometheusIntegrationRequest;

import com.rootlens.backend.integration.entity.Integration;
import com.rootlens.backend.integration.enums.IntegrationType;
import com.rootlens.backend.integration.repository.IntegrationRepository;

import com.rootlens.backend.project.entity.Project;
import com.rootlens.backend.project.service.ProjectAccessService;
import com.rootlens.backend.security.EncryptionService;

import lombok.RequiredArgsConstructor;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.json.JsonMapper;

import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class MonitoringIntegrationService {

    private final IntegrationRepository integrationRepository;
    private final ProjectAccessService projectAccessService;
    private final EncryptionService encryptionService;
    private final JsonMapper jsonMapper;

    @Value("${app.prometheus.base-url}")
    private String prometheusBaseUrl;

    @Value("${app.loki.base-url}")
    private String lokiBaseUrl;

    @Value("${app.grafana.base-url}")
    private String grafanaBaseUrl;

    // 1. Configure Prometheus
    @Transactional
    public IntegrationResponse connectPrometheus(
            UUID projectId,
            UUID userId,
            PrometheusIntegrationRequest request) {

        validateBaseUrl(
                request.baseUrl(),
                prometheusBaseUrl
        );

        Map<String, String> configuration = Map.of(
                "job", request.job().trim()
        );

        return saveIntegration(
                projectId,
                userId,
                IntegrationType.PROMETHEUS,
                prometheusBaseUrl,
                configuration,
                request.accessToken()
        );
    }

    // 2. Configure Loki
    @Transactional
    public IntegrationResponse connectLoki(
            UUID projectId,
            UUID userId,
            LokiIntegrationRequest request) {

        validateBaseUrl(
                request.baseUrl(),
                lokiBaseUrl
        );

        Map<String, String> configuration = Map.of(
                "application", request.application().trim()
        );

        return saveIntegration(
                projectId,
                userId,
                IntegrationType.LOKI,
                lokiBaseUrl,
                configuration,
                request.accessToken()
        );
    }

    // 3. Configure Grafana
    @Transactional
    public IntegrationResponse connectGrafana(
            UUID projectId,
            UUID userId,
            GrafanaIntegrationRequest request) {

        validateBaseUrl(
                request.baseUrl(),
                grafanaBaseUrl
        );

        Map<String, String> configuration = Map.of(
                "dashboardUid", request.dashboardUid().trim()
        );

        return saveIntegration(
                projectId,
                userId,
                IntegrationType.GRAFANA,
                grafanaBaseUrl,
                configuration,
                request.accessToken()
        );
    }

    // 4. Common integration storage logic
    private IntegrationResponse saveIntegration(
            UUID projectId,
            UUID userId,
            IntegrationType type,
            String baseUrl,
            Map<String, String> configuration,
            String accessToken) {

        // Verify project ownership
        Project project =
                projectAccessService.getEditableProject(
                        projectId,
                        userId
                );

        String normalizedUrl =
                normalizeUrl(baseUrl);

        // Find existing integration
        Integration existingIntegration =
                integrationRepository
                        .findByProject_IdAndType(projectId, type)
                        .orElse(null);

        String encryptedToken = null;

        // Encrypt credentials when provided
        if (accessToken != null && !accessToken.isBlank()) {

            encryptedToken = encryptionService.encrypt(
                    accessToken.trim(),
                    projectId,
                    type
            );

        } else if (existingIntegration != null) {

            // Preserve previously stored credentials
            encryptedToken =
                    existingIntegration.readEncryptedCredentials();
        }

        // Convert configuration into JSON
        String configurationJson =
                jsonMapper.writeValueAsString(configuration);

        Integration integration;

        if (existingIntegration == null) {

            integration = new Integration(
                    project,
                    type,
                    normalizedUrl,
                    configurationJson,
                    encryptedToken
            );

        } else {

            integration = existingIntegration;

            integration.updateConfiguration(
                    normalizedUrl,
                    configurationJson,
                    encryptedToken
            );
        }

        Integration savedIntegration =
                integrationRepository.saveAndFlush(integration);

        return mapToResponse(
                savedIntegration,
                configuration
        );
    }

    // 5. Validate allowed service URL
    private void validateBaseUrl(
            String requestedUrl,
            String allowedUrl) {

        if (!normalizeUrl(requestedUrl)
                .equals(normalizeUrl(allowedUrl))) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Monitoring service URL is not allowed"
            );
        }
    }

    // 6. Normalize URL
    private String normalizeUrl(String url) {

        return url.trim().replaceAll("/+$", "");
    }

    // 7. Convert entity to response
    private IntegrationResponse mapToResponse(
            Integration integration,
            Map<String, String> configuration) {

        return new IntegrationResponse(
                integration.getId(),
                integration.getProject().getId(),
                integration.getType(),
                integration.getStatus(),
                integration.getBaseUrl(),
                configuration,
                integration.hasCredentials(),
                integration.getLastVerifiedAt(),
                integration.getLastError(),
                integration.getCreatedAt(),
                integration.getUpdatedAt()
        );
    }
}