package com.rootlens.backend.integration.service;

import com.rootlens.backend.integration.client.GitHubClient;
import com.rootlens.backend.integration.dto.GitHubIntegrationRequest;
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
public class GitHubIntegrationService {

    private final IntegrationRepository integrationRepository;
    private final ProjectAccessService projectAccessService;
    private final GitHubClient gitHubClient;
    private final EncryptionService encryptionService;
    private final JsonMapper jsonMapper;
    private final TransactionTemplate transactionTemplate;

    // Connect or update GitHub integration
    public IntegrationResponse connectGitHub(
            UUID projectId,
            UUID userId,
            GitHubIntegrationRequest request) {

        // Verify project ownership
        projectAccessService.getEditableProject(
                projectId,
                userId
        );

        String owner = request.owner().trim();
        String repository = request.repository().trim();
        String branch = request.branch().trim();
        String accessToken = request.accessToken().trim();

        // Verify GitHub connection
        gitHubClient.verifyRepository(
                owner,
                repository,
                branch,
                accessToken
        );

        // Encrypt GitHub access token
        String encryptedToken = encryptionService.encrypt(
                accessToken,
                projectId,
                IntegrationType.GITHUB
        );

        // Prepare non-sensitive configuration
        Map<String, String> configuration = Map.of(
                "owner", owner,
                "repository", repository,
                "branch", branch
        );

        String configurationJson =
                jsonMapper.writeValueAsString(configuration);

        // Save integration inside database transaction
        return transactionTemplate.execute(transaction -> {

            Project project =
                    projectAccessService.getEditableProject(
                            projectId,
                            userId
                    );

            Integration integration = integrationRepository
                    .findByProject_IdAndType(
                            projectId,
                            IntegrationType.GITHUB
                    )
                    .orElseGet(() -> new Integration(
                            project,
                            IntegrationType.GITHUB,
                            GitHubClient.BASE_URL,
                            configurationJson,
                            encryptedToken
                    ));

            integration.updateConfiguration(
                    GitHubClient.BASE_URL,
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