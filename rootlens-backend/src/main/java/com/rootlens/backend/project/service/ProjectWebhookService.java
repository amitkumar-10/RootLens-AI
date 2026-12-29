package com.rootlens.backend.project.service;

import com.rootlens.backend.project.dto.WebhookResponse;
import com.rootlens.backend.project.entity.Project;
import com.rootlens.backend.project.repository.ProjectRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ProjectWebhookService {

    private final ProjectRepository projectRepository;
    private final ProjectAccessService projectAccessService;
    private final PasswordEncoder passwordEncoder;

    private final SecureRandom secureRandom = new SecureRandom();

    @Value("${app.backend.url}")
    private String backendUrl;

    // Generate secure random webhook secret
    private String generateSecret() {

        byte[] bytes = new byte[32];

        secureRandom.nextBytes(bytes);

        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(bytes);
    }

    // Build project-specific webhook URL
    private String buildWebhookUrl(UUID projectId) {

        return backendUrl.replaceAll("/+$", "")
                + "/api/v1/webhooks/alerts/"
                + projectId;
    }

    // Generate or rotate webhook secret
    @Transactional
    public WebhookResponse generateWebhook(
            UUID projectId,
            UUID userId) {

        Project project =
                projectAccessService.getEditableProject(
                        projectId,
                        userId
                );

        String rawSecret = generateSecret();

        String hashedSecret =
                passwordEncoder.encode(rawSecret);

        project.updateWebhookSecret(hashedSecret);

        projectRepository.saveAndFlush(project);

        return new WebhookResponse(
                project.getId(),
                buildWebhookUrl(project.getId()),
                rawSecret,
                true,
                project.getWebhookSecretUpdatedAt()
        );
    }

    // Retrieve webhook configuration
    @Transactional(readOnly = true)
    public WebhookResponse getWebhook(
            UUID projectId,
            UUID userId) {

        Project project =
                projectAccessService.getOwnedProject(
                        projectId,
                        userId
                );

        return new WebhookResponse(
                project.getId(),
                buildWebhookUrl(project.getId()),
                null,
                project.isWebhookConfigured(),
                project.getWebhookSecretUpdatedAt()
        );
    }

    // Revoke webhook secret
    @Transactional
    public void revokeWebhook(
            UUID projectId,
            UUID userId) {

        Project project =
                projectAccessService.getOwnedProject(
                        projectId,
                        userId
                );

        project.revokeWebhookSecret();

        projectRepository.save(project);
    }
}