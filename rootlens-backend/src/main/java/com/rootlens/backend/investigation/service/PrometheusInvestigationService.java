package com.rootlens.backend.investigation.service;

import com.rootlens.backend.incident.entity.Incident;
import com.rootlens.backend.incident.repository.IncidentRepository;

import com.rootlens.backend.integration.client.PrometheusClient;
import com.rootlens.backend.integration.entity.Integration;
import com.rootlens.backend.integration.enums.IntegrationType;
import com.rootlens.backend.integration.repository.IntegrationRepository;

import com.rootlens.backend.investigation.dto.prometheus.PrometheusConfig;
import com.rootlens.backend.investigation.dto.prometheus.PrometheusMetricResponse;
import com.rootlens.backend.investigation.enums.PrometheusMetricType;

import com.rootlens.backend.project.service.ProjectAccessService;
import com.rootlens.backend.security.EncryptionService;

import lombok.RequiredArgsConstructor;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.json.JsonMapper;

import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PrometheusInvestigationService {

    private final InvestigationIntegrationService integrationService;
    private final IntegrationRepository integrationRepository;
    private final IncidentRepository incidentRepository;
    private final ProjectAccessService projectAccessService;
    private final PrometheusClient prometheusClient;
    private final EncryptionService encryptionService;
    private final JsonMapper jsonMapper;
    private final TransactionTemplate transactionTemplate;

    @Value("${app.prometheus.project-id}")
    private UUID authorizedProjectId;

    @Value("${app.prometheus.job}")
    private String authorizedJob;

    // 1. Retrieve incident metrics
    public PrometheusMetricResponse getMetrics(
            UUID projectId,
            UUID incidentId,
            UUID claimId,
            PrometheusMetricType type) {

        Integration integration = integrationService
                .getIntegration(
                        projectId,
                        incidentId,
                        claimId,
                        IntegrationType.PROMETHEUS
                );

        PrometheusConfig config = readConfiguration(
                integration,
                projectId
        );

        Incident incident = incidentRepository
                .findByIdAndProject_Id(incidentId, projectId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Incident not found"
                ));

        String token = decryptOptionalToken(
                integration,
                projectId
        );

        return prometheusClient.getMetrics(
                integration.getBaseUrl(),
                config.job(),
                token,
                type,
                incident.getStartedAt()
        );
    }

    // 2. Verify pending Prometheus integration
    public void verifyConnection(
            UUID projectId,
            UUID userId) {

        projectAccessService.getEditableProject(
                projectId,
                userId
        );

        Integration integration = integrationRepository
                .findByProject_IdAndType(
                        projectId,
                        IntegrationType.PROMETHEUS
                )
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Prometheus integration not found"
                ));

        if (integration.getStatus() ==
                com.rootlens.backend.integration.enums
                        .IntegrationStatus.DISABLED) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Prometheus integration is disabled"
            );
        }

        PrometheusConfig config = readConfiguration(
                integration,
                projectId
        );

        String token = decryptOptionalToken(
                integration,
                projectId
        );

        prometheusClient.verifyTarget(
                integration.getBaseUrl(),
                config.job(),
                token
        );

        // Save successful verification
        transactionTemplate.executeWithoutResult(transaction -> {

            projectAccessService.getEditableProject(
                    projectId,
                    userId
            );

            Integration current = integrationRepository
                    .findForUpdate(
                            integration.getId(),
                            projectId
                    )
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.NOT_FOUND,
                            "Prometheus integration not found"
                    ));

            if (!Objects.equals(
                    current.getUpdatedAt(),
                    integration.getUpdatedAt()
            ) || current.getStatus() != integration.getStatus()) {

                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Integration changed during verification"
                );
            }

            current.markConnected();

            integrationRepository.saveAndFlush(current);
        });
    }

    // 3. Read and authorize job configuration
    private PrometheusConfig readConfiguration(
            Integration integration,
            UUID projectId) {

        PrometheusConfig config;

        try {

            config = jsonMapper.readValue(
                    integration.getConfiguration(),
                    PrometheusConfig.class
            );

        } catch (RuntimeException ex) {

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Invalid Prometheus configuration"
            );
        }

        if (config == null ||
                !authorizedProjectId.equals(projectId) ||
                !authorizedJob.equals(config.job())) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Prometheus target is not authorized"
            );
        }

        return config;
    }

    // 4. Decrypt credentials when configured
    private String decryptOptionalToken(
            Integration integration,
            UUID projectId) {

        if (!integration.hasCredentials()) {
            return null;
        }

        try {

            return encryptionService.decrypt(
                    integration.readEncryptedCredentials(),
                    projectId,
                    IntegrationType.PROMETHEUS
            );

        } catch (IllegalArgumentException |
                 IllegalStateException ex) {

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to decrypt Prometheus credentials"
            );
        }
    }
}