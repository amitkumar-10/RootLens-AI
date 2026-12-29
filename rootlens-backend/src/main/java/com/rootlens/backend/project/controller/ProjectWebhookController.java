package com.rootlens.backend.project.controller;

import com.rootlens.backend.project.dto.WebhookResponse;
import com.rootlens.backend.project.service.ProjectWebhookService;

import lombok.RequiredArgsConstructor;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/webhook")
@RequiredArgsConstructor
public class ProjectWebhookController {

    private final ProjectWebhookService projectWebhookService;

    // Generate or rotate webhook
    @PostMapping
    public ResponseEntity<WebhookResponse> generateWebhook(
            @PathVariable UUID projectId,
            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        WebhookResponse response =
                projectWebhookService.generateWebhook(
                        projectId,
                        userId
                );

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(response);
    }

    // Get webhook configuration
    @GetMapping
    public ResponseEntity<WebhookResponse> getWebhook(
            @PathVariable UUID projectId,
            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        WebhookResponse response =
                projectWebhookService.getWebhook(
                        projectId,
                        userId
                );

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(response);
    }

    // Revoke webhook
    @DeleteMapping
    public ResponseEntity<Void> revokeWebhook(
            @PathVariable UUID projectId,
            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        projectWebhookService.revokeWebhook(
                projectId,
                userId
        );

        return ResponseEntity.noContent().build();
    }
}