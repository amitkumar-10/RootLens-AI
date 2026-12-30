package com.rootlens.backend.investigation.service;

import com.rootlens.backend.incident.entity.Incident;
import com.rootlens.backend.incident.repository.IncidentRepository;

import com.rootlens.backend.integration.client.LokiClient;
import com.rootlens.backend.integration.entity.Integration;
import com.rootlens.backend.integration.enums.IntegrationStatus;
import com.rootlens.backend.integration.enums.IntegrationType;
import com.rootlens.backend.integration.repository.IntegrationRepository;

import com.rootlens.backend.investigation.dto.loki.LokiConfig;
import com.rootlens.backend.investigation.dto.loki.LokiLogResponse;
import com.rootlens.backend.investigation.dto.loki.LokiErrorFrequencyResponse;

import com.rootlens.backend.project.service.ProjectAccessService;
import com.rootlens.backend.security.EncryptionService;

import lombok.RequiredArgsConstructor;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class LokiInvestigationService {

    private final InvestigationIntegrationService integrationService;
    private final IntegrationRepository integrationRepository;
    private final IncidentRepository incidentRepository;
    private final ProjectAccessService projectAccessService;
    private final EncryptionService encryptionService;
    private final LokiClient lokiClient;
    private final JsonMapper jsonMapper;
    private final TransactionTemplate transactionTemplate;

    @Value("${app.loki.project-id}")
    private UUID authorizedProjectId;

    @Value("${app.loki.application}")
    private String authorizedApplication;

    // 1. Get application logs
    public LokiLogResponse getApplicationLogs(
            UUID projectId,
            UUID incidentId,
            UUID claimId) {

        Integration integration = getIntegration(
                projectId,
                incidentId,
                claimId
        );

        LokiConfig config = readConfiguration(
                integration,
                projectId
        );

        Instant incidentTime = getIncidentTime(
                projectId,
                incidentId
        );

        return lokiClient.getApplicationLogs(
                integration.getBaseUrl(),
                config.application(),
                decryptOptionalToken(integration, projectId),
                incidentTime
        );
    }

    // 2. Get exception logs
    public LokiLogResponse getExceptionLogs(
            UUID projectId,
            UUID incidentId,
            UUID claimId) {

        Integration integration = getIntegration(
                projectId,
                incidentId,
                claimId
        );

        LokiConfig config = readConfiguration(
                integration,
                projectId
        );

        Instant incidentTime = getIncidentTime(
                projectId,
                incidentId
        );

        return lokiClient.getExceptionLogs(
                integration.getBaseUrl(),
                config.application(),
                decryptOptionalToken(integration, projectId),
                incidentTime
        );
    }

    // 3. Get error frequency
    public LokiErrorFrequencyResponse getErrorFrequency(
            UUID projectId,
            UUID incidentId,
            UUID claimId) {

        Integration integration = getIntegration(
                projectId,
                incidentId,
                claimId
        );

        LokiConfig config = readConfiguration(
                integration,
                projectId
        );

        Instant incidentTime = getIncidentTime(
                projectId,
                incidentId
        );

        return lokiClient.getErrorFrequency(
                integration.getBaseUrl(),
                config.application(),
                decryptOptionalToken(integration, projectId),
                incidentTime
        );
    }

    // 4. Verify Loki integration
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
                        IntegrationType.LOKI
                )
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Loki integration not found"
                ));

        if (integration.getStatus() ==
                IntegrationStatus.DISABLED) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Loki integration is disabled"
            );
        }

        LokiConfig config = readConfiguration(
                integration,
                projectId
        );

        String token = decryptOptionalToken(
                integration,
                projectId
        );

        lokiClient.verifyApplication(
                integration.getBaseUrl(),
                config.application(),
                token
        );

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
                            "Loki integration not found"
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

    // 5. Validate investigation access
    private Integration getIntegration(
            UUID projectId,
            UUID incidentId,
            UUID claimId) {

        return integrationService.getIntegration(
                projectId,
                incidentId,
                claimId,
                IntegrationType.LOKI
        );
    }

    // 6. Retrieve incident timestamp
    private Instant getIncidentTime(
            UUID projectId,
            UUID incidentId) {

        Incident incident = incidentRepository
                .findByIdAndProject_Id(
                        incidentId,
                        projectId
                )
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Incident not found"
                ));

        return incident.getStartedAt();
    }

    // 7. Read application configuration
    private LokiConfig readConfiguration(
            Integration integration,
            UUID projectId) {

        LokiConfig config;

        try {

            config = jsonMapper.readValue(
                    integration.getConfiguration(),
                    LokiConfig.class
            );

        } catch (RuntimeException ex) {

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Invalid Loki configuration"
            );
        }

        if (config == null ||
                !authorizedProjectId.equals(projectId) ||
                !authorizedApplication.equals(
                        config.application()
                )) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Loki application is not authorized"
            );
        }

        return config;
    }

    // 8. Decrypt optional Loki access token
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
                    IntegrationType.LOKI
            );

        } catch (IllegalArgumentException |
                 IllegalStateException ex) {

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to decrypt Loki credentials"
            );
        }
    }
}