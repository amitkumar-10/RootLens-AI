package com.rootlens.backend.integration.service;

import com.rootlens.backend.integration.client.GitHubClient;
import com.rootlens.backend.integration.client.JenkinsClient;
import com.rootlens.backend.integration.client.MonitoringClient;
import com.rootlens.backend.integration.dto.IntegrationResponse;
import com.rootlens.backend.integration.entity.Integration;
import com.rootlens.backend.integration.enums.IntegrationStatus;
import com.rootlens.backend.integration.repository.IntegrationRepository;
import com.rootlens.backend.project.service.ProjectAccessService;
import com.rootlens.backend.security.EncryptionService;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class IntegrationManagementService {

    private final IntegrationRepository integrationRepository;
    private final ProjectAccessService projectAccessService;
    private final EncryptionService encryptionService;

    private final GitHubClient gitHubClient;
    private final JenkinsClient jenkinsClient;
    private final MonitoringClient monitoringClient;

    private final JsonMapper jsonMapper;
    private final TransactionTemplate transactionTemplate;

    // 1. Get all project integrations
    @Transactional(readOnly = true)
    public List<IntegrationResponse> getAllIntegrations(
            UUID projectId,
            UUID userId) {

        projectAccessService.getOwnedProject(
                projectId,
                userId
        );

        return integrationRepository
                .findAllByProject_Id(projectId)
                .stream()
                .map(this::mapToResponse)
                .toList();
    }

    // 2. Get individual integration
    @Transactional(readOnly = true)
    public IntegrationResponse getIntegration(
            UUID projectId,
            UUID integrationId,
            UUID userId) {

        projectAccessService.getOwnedProject(
                projectId,
                userId
        );

        Integration integration = findIntegration(
                projectId,
                integrationId
        );

        return mapToResponse(integration);
    }

    // 3. Verify external service connection
    public IntegrationResponse verifyIntegration(
            UUID projectId,
            UUID integrationId,
            UUID userId) {

        Integration integration = transactionTemplate.execute(
                transaction -> {

                    projectAccessService.getEditableProject(
                            projectId,
                            userId
                    );

                    return findIntegration(
                            projectId,
                            integrationId
                    );
                }
        );

        if (integration.getStatus() == IntegrationStatus.DISABLED) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Enable integration before verification"
            );
        }

        Instant previousUpdate = integration.getUpdatedAt();

        Map<String, String> configuration =
                readConfiguration(integration);

        String accessToken = null;

        if (integration.hasCredentials()) {

            accessToken = encryptionService.decrypt(
                    integration.readEncryptedCredentials(),
                    projectId,
                    integration.getType()
            );
        }

        String failure = null;

        try {

            // External HTTP calls outside database transaction
            switch (integration.getType()) {

                case GITHUB -> gitHubClient.verifyRepository(
                        configuration.get("owner"),
                        configuration.get("repository"),
                        configuration.get("branch"),
                        accessToken
                );

                case JENKINS -> jenkinsClient.verifyJob(
                        integration.getBaseUrl(),
                        configuration.get("username"),
                        accessToken,
                        configuration.get("jobName")
                );

                case PROMETHEUS, LOKI, GRAFANA ->
                        monitoringClient.verify(
                                integration.getType(),
                                integration.getBaseUrl(),
                                accessToken,
                                configuration
                        );
            }

        } catch (ResponseStatusException ex) {

            failure = ex.getReason() != null
                    ? ex.getReason()
                    : "Connection verification failed";
        }

        String verificationError = failure;

        // Save verification result
        return transactionTemplate.execute(transaction -> {

            projectAccessService.getEditableProject(
                    projectId,
                    userId
            );

            Integration current = integrationRepository
                    .findForUpdate(integrationId, projectId)
                    .orElseThrow(this::integrationNotFound);

            if (!Objects.equals(
                    previousUpdate,
                    current.getUpdatedAt())) {

                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Integration changed during verification"
                );
            }

            if (verificationError == null) {

                current.markConnected();

            } else {

                current.markFailed(verificationError);
            }

            Integration saved =
                    integrationRepository.saveAndFlush(current);

            return mapToResponse(saved);
        });
    }

    // 4. Enable integration
    @Transactional
    public IntegrationResponse enableIntegration(
            UUID projectId,
            UUID integrationId,
            UUID userId) {

        projectAccessService.getEditableProject(
                projectId,
                userId
        );

        Integration integration = findIntegration(
                projectId,
                integrationId
        );

        integration.enable();

        return mapToResponse(
                integrationRepository.saveAndFlush(integration)
        );
    }

    // 5. Disable integration
    @Transactional
    public IntegrationResponse disableIntegration(
            UUID projectId,
            UUID integrationId,
            UUID userId) {

        projectAccessService.getEditableProject(
                projectId,
                userId
        );

        Integration integration = findIntegration(
                projectId,
                integrationId
        );

        integration.disable();

        return mapToResponse(
                integrationRepository.saveAndFlush(integration)
        );
    }

    // 6. Remove integration
    @Transactional
    public void deleteIntegration(
            UUID projectId,
            UUID integrationId,
            UUID userId) {

        projectAccessService.getEditableProject(
                projectId,
                userId
        );

        Integration integration = findIntegration(
                projectId,
                integrationId
        );

        integrationRepository.delete(integration);
    }

    // Find integration belonging to project
    private Integration findIntegration(
            UUID projectId,
            UUID integrationId) {

        return integrationRepository
                .findByIdAndProject_Id(
                        integrationId,
                        projectId
                )
                .orElseThrow(this::integrationNotFound);
    }

    // Common exception
    private ResponseStatusException integrationNotFound() {

        return new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Integration not found"
        );
    }

    // Convert stored JSON into Map
    private Map<String, String> readConfiguration(
            Integration integration) {

        return jsonMapper.readValue(
                integration.getConfiguration(),
                new TypeReference<Map<String, String>>() {}
        );
    }

    // Convert entity into response DTO
    private IntegrationResponse mapToResponse(
            Integration integration) {

        return new IntegrationResponse(
                integration.getId(),
                integration.getProject().getId(),
                integration.getType(),
                integration.getStatus(),
                integration.getBaseUrl(),
                readConfiguration(integration),
                integration.hasCredentials(),
                integration.getLastVerifiedAt(),
                integration.getLastError(),
                integration.getCreatedAt(),
                integration.getUpdatedAt()
        );
    }
}