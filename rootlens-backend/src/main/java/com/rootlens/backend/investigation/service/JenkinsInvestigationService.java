package com.rootlens.backend.investigation.service;

import com.rootlens.backend.integration.client.JenkinsClient;
import com.rootlens.backend.integration.entity.Integration;
import com.rootlens.backend.integration.enums.IntegrationType;

import com.rootlens.backend.investigation.dto.jenkins.JenkinsBuildResponse;
import com.rootlens.backend.investigation.dto.jenkins.JenkinsBuildDetailsResponse;
import com.rootlens.backend.investigation.dto.jenkins.JenkinsBuildLogsResponse;
import com.rootlens.backend.investigation.dto.jenkins.JenkinsJobConfig;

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
public class JenkinsInvestigationService {

    private final InvestigationIntegrationService integrationService;
    private final JenkinsClient jenkinsClient;
    private final EncryptionService encryptionService;
    private final JsonMapper jsonMapper;

    // 1. Get recent Jenkins builds
    public List<JenkinsBuildResponse> getRecentBuilds(
            UUID projectId,
            UUID incidentId,
            UUID claimId) {

        Integration integration = getIntegration(
                projectId,
                incidentId,
                claimId
        );

        JenkinsJobConfig config =
                readConfiguration(integration);

        String apiToken = decryptToken(
                integration,
                projectId
        );

        return jenkinsClient.getRecentBuilds(
                integration.getBaseUrl(),
                config.username(),
                apiToken,
                config.jobName()
        );
    }

    // 2. Get specific Jenkins build details
    public JenkinsBuildDetailsResponse getBuildDetails(
            UUID projectId,
            UUID incidentId,
            UUID claimId,
            int buildNumber) {

        Integration integration = getIntegration(
                projectId,
                incidentId,
                claimId
        );

        JenkinsJobConfig config =
                readConfiguration(integration);

        String apiToken = decryptToken(
                integration,
                projectId
        );

        validateRecentBuild(
                integration,
                config,
                apiToken,
                buildNumber
        );

        return jenkinsClient.getBuildDetails(
                integration.getBaseUrl(),
                config.username(),
                apiToken,
                config.jobName(),
                buildNumber
        );
    }

    // 3. Get sanitized Jenkins build logs
    public JenkinsBuildLogsResponse getBuildLogs(
            UUID projectId,
            UUID incidentId,
            UUID claimId,
            int buildNumber) {

        Integration integration = getIntegration(
                projectId,
                incidentId,
                claimId
        );

        JenkinsJobConfig config =
                readConfiguration(integration);

        String apiToken = decryptToken(
                integration,
                projectId
        );

        validateRecentBuild(
                integration,
                config,
                apiToken,
                buildNumber
        );

        return jenkinsClient.getBuildLogs(
                integration.getBaseUrl(),
                config.username(),
                apiToken,
                config.jobName(),
                buildNumber
        );
    }

    // 4. Validate investigation and Jenkins integration
    private Integration getIntegration(
            UUID projectId,
            UUID incidentId,
            UUID claimId) {

        return integrationService.getAuthenticatedIntegration(
                projectId,
                incidentId,
                claimId,
                IntegrationType.JENKINS
        );
    }

    // 5. Read Jenkins configuration from PostgreSQL
    private JenkinsJobConfig readConfiguration(
            Integration integration) {

        JenkinsJobConfig config;

        try {

            config = jsonMapper.readValue(
                    integration.getConfiguration(),
                    JenkinsJobConfig.class
            );

        } catch (RuntimeException ex) {

            throw invalidConfiguration();
        }

        if (config == null ||
                config.username() == null ||
                config.username().isBlank() ||
                config.jobName() == null ||
                config.jobName().isBlank()) {

            throw invalidConfiguration();
        }

        return config;
    }

    // 6. Decrypt Jenkins API token
    private String decryptToken(
            Integration integration,
            UUID projectId) {

        try {

            return encryptionService.decrypt(
                    integration.readEncryptedCredentials(),
                    projectId,
                    IntegrationType.JENKINS
            );

        } catch (IllegalArgumentException |
                 IllegalStateException ex) {

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to decrypt Jenkins credentials"
            );
        }
    }

    // 7. Restrict investigation to recent builds
    private void validateRecentBuild(
            Integration integration,
            JenkinsJobConfig config,
            String apiToken,
            int buildNumber) {

        if (buildNumber <= 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid Jenkins build number"
            );
        }

        List<JenkinsBuildResponse> recentBuilds =
                jenkinsClient.getRecentBuilds(
                        integration.getBaseUrl(),
                        config.username(),
                        apiToken,
                        config.jobName()
                );

        boolean allowed = recentBuilds.stream()
                .anyMatch(build ->
                        build.buildNumber() == buildNumber
                );

        if (!allowed) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Build is outside the allowed investigation scope"
            );
        }
    }

    // 8. Invalid configuration exception
    private ResponseStatusException invalidConfiguration() {

        return new ResponseStatusException(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Invalid Jenkins integration configuration"
        );
    }
}