package com.rootlens.backend.webhook.security;

import com.rootlens.backend.project.entity.Project;
import com.rootlens.backend.project.enums.ProjectStatus;
import com.rootlens.backend.project.repository.ProjectRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class WebhookAuthenticationService {

    private final ProjectRepository projectRepository;
    private final PasswordEncoder passwordEncoder;

    private static final Pattern SECRET_PATTERN =
            Pattern.compile("[A-Za-z0-9_-]{43}");

    public boolean authenticate(
            String projectId,
            String webhookSecret) {

        // Validate incoming credentials
        if (projectId == null
                || webhookSecret == null
                || !SECRET_PATTERN.matcher(webhookSecret).matches()) {

            return false;
        }

        UUID id;

        // Validate project UUID
        try {

            id = UUID.fromString(projectId);

        } catch (IllegalArgumentException ex) {

            return false;
        }

        // Find active project with enabled owner
        Optional<Project> optionalProject =
                projectRepository
                        .findByIdAndStatusAndOwner_EnabledTrue(
                                id,
                                ProjectStatus.ACTIVE
                        );

        if (optionalProject.isEmpty()) {
            return false;
        }

        Project project = optionalProject.get();

        // Verify webhook configuration
        if (!project.isWebhookConfigured()) {
            return false;
        }

        // Compare incoming secret with stored BCrypt hash
        return passwordEncoder.matches(
                webhookSecret,
                project.getWebhookSecretHash()
        );
    }
}