package com.rootlens.backend.integration.service;

import com.rootlens.backend.integration.client.JenkinsClient;
import com.rootlens.backend.integration.dto.JenkinsIntegrationRequest;
import com.rootlens.backend.integration.dto.IntegrationResponse;
import com.rootlens.backend.integration.entity.Integration;
import com.rootlens.backend.integration.enums.IntegrationType;
import com.rootlens.backend.integration.repository.IntegrationRepository;
import com.rootlens.backend.project.entity.Project;
import com.rootlens.backend.project.service.ProjectAccessService;
import com.rootlens.backend.security.EncryptionService;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.databind.json.JsonMapper;

import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class JenkinsIntegrationService {

    private final IntegrationRepository integrationRepository;
    private final ProjectAccessService projectAccessService;
    private final JenkinsClient jenkinsClient;
    private final EncryptionService encryptionService;
    private final JsonMapper jsonMapper;
    private final TransactionTemplate transactionTemplate;

    // Connect or update Jenkins integration
    public IntegrationResponse connectJenkins(
            UUID projectId,
            UUID userId,
            JenkinsIntegrationRequest request) {

        // Verify project ownership
        projectAccessService.getEditableProject(
                projectId,
                userId
        );

        String baseUrl = request.baseUrl()
                .trim()
                .replaceAll("/+$", "");

        String username = request.username().trim();
        String apiToken = request.apiToken().trim();
        String jobName = request.jobName().trim();

        // Verify Jenkins connection
        jenkinsClient.verifyJob(
                baseUrl,
                username,
                apiToken,
                jobName
        );

        // Encrypt Jenkins API token
        String encryptedToken = encryptionService.encrypt(
                apiToken,
                projectId,
                IntegrationType.JENKINS
        );

        // Prepare non-sensitive configuration
        Map<String, String> configuration = Map.of(
                "username", username,
                "jobName", jobName
        );

        String configurationJson =
                jsonMapper.writeValueAsString(configuration);

        // Save integration
        return transactionTemplate.execute(transaction -> {

            Project project =
                    projectAccessService.getEditableProject(
                            projectId,
                            userId
                    );

            Integration integration = integrationRepository
                    .findByProject_IdAndType(
                            projectId,
                            IntegrationType.JENKINS
                    )
                    .orElseGet(() -> new Integration(
                            project,
                            IntegrationType.JENKINS,
                            baseUrl,
                            configurationJson,
                            encryptedToken
                    ));

            integration.updateConfiguration(
                    baseUrl,
                    configurationJson,
                    encryptedToken
            );

            integration.markConnected();

            Integration savedIntegration =
                    integrationRepository.saveAndFlush(
                            integration
                    );

            return new IntegrationResponse(
                    savedIntegration.getId(),
                    projectId,
                    savedIntegration.getType(),
                    savedIntegration.getStatus(),
                    savedIntegration.getBaseUrl(),
                    configuration,
                    savedIntegration.hasCredentials(),
                    savedIntegration.getLastVerifiedAt(),
                    savedIntegration.getLastError(),
                    savedIntegration.getCreatedAt(),
                    savedIntegration.getUpdatedAt()
            );
        });
    }
}