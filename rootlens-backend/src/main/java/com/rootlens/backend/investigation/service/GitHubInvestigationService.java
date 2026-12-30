package com.rootlens.backend.investigation.service;

import com.rootlens.backend.integration.client.GitHubClient;
import com.rootlens.backend.integration.entity.Integration;
import com.rootlens.backend.integration.enums.IntegrationType;

import com.rootlens.backend.investigation.dto.github.GitHubChangedFileResponse;
import com.rootlens.backend.investigation.dto.github.GitHubCommitDetailsResponse;
import com.rootlens.backend.investigation.dto.github.GitHubCommitResponse;
import com.rootlens.backend.investigation.dto.github.GitHubRepositoryConfig;

import com.rootlens.backend.security.EncryptionService;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class GitHubInvestigationService {

    private final InvestigationIntegrationService integrationService;
    private final GitHubClient gitHubClient;
    private final EncryptionService encryptionService;
    private final JsonMapper jsonMapper;

    // 1. Get recent commits
    public List<GitHubCommitResponse> getRecentCommits(
            UUID projectId,
            UUID incidentId,
            UUID claimId) {

        Integration integration = getIntegration(
                projectId,
                incidentId,
                claimId
        );

        GitHubRepositoryConfig config =
                readConfiguration(integration);

        String token = decryptToken(integration, projectId);

        return gitHubClient.getRecentCommits(
                config.owner(),
                config.repository(),
                config.branch(),
                token
        );
    }

    // 2. Get specific commit details
    public GitHubCommitDetailsResponse getCommitDetails(
            UUID projectId,
            UUID incidentId,
            UUID claimId,
            String sha) {

        Integration integration = getIntegration(
                projectId,
                incidentId,
                claimId
        );

        GitHubRepositoryConfig config =
                readConfiguration(integration);

        String token = decryptToken(integration, projectId);

        validateRecentCommit(config, token, sha);

        return gitHubClient.getCommitDetails(
                config.owner(),
                config.repository(),
                config.branch(),
                sha,
                token
        );
    }

    // 3. Get changed files
    public List<GitHubChangedFileResponse> getChangedFiles(
            UUID projectId,
            UUID incidentId,
            UUID claimId,
            String sha) {

        return getCommitDetails(
                projectId,
                incidentId,
                claimId,
                sha
        ).files();
    }

    // 4. Validate investigation and GitHub integration
    private Integration getIntegration(
            UUID projectId,
            UUID incidentId,
            UUID claimId) {

        return integrationService.getAuthenticatedIntegration(
                projectId,
                incidentId,
                claimId,
                IntegrationType.GITHUB
        );
    }

    // 5. Read repository configuration from PostgreSQL
    private GitHubRepositoryConfig readConfiguration(
            Integration integration) {

        GitHubRepositoryConfig config;

        try {

            config = jsonMapper.readValue(
                    integration.getConfiguration(),
                    GitHubRepositoryConfig.class
            );

        } catch (RuntimeException ex) {

            throw invalidConfiguration();
        }

        if (config == null ||
                config.owner() == null ||
                config.owner().isBlank() ||
                config.repository() == null ||
                config.repository().isBlank() ||
                config.branch() == null ||
                config.branch().isBlank()) {

            throw invalidConfiguration();
        }

        return config;
    }

    // 6. Decrypt GitHub access token
    private String decryptToken(
            Integration integration,
            UUID projectId) {

        try {

            return encryptionService.decrypt(
                    integration.readEncryptedCredentials(),
                    projectId,
                    IntegrationType.GITHUB
            );

        } catch (IllegalArgumentException |
                 IllegalStateException ex) {

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to decrypt GitHub credentials"
            );
        }
    }

    // 7. Restrict access to recent commits on configured branch
    private void validateRecentCommit(
            GitHubRepositoryConfig config,
            String token,
            String sha) {

        if (sha == null ||
                !sha.matches("[a-fA-F0-9]{40}")) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid commit SHA"
            );
        }

        List<GitHubCommitResponse> recentCommits =
                gitHubClient.getRecentCommits(
                        config.owner(),
                        config.repository(),
                        config.branch(),
                        token
                );

        boolean allowed = recentCommits.stream()
                .anyMatch(commit ->
                        commit.sha().equalsIgnoreCase(sha)
                );

        if (!allowed) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Commit is outside the allowed investigation scope"
            );
        }
    }

    // 8. Invalid configuration exception
    private ResponseStatusException invalidConfiguration() {

        return new ResponseStatusException(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Invalid GitHub integration configuration"
        );
    }
}