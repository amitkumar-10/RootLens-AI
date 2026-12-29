package com.rootlens.backend.integration.controller;

import com.rootlens.backend.integration.dto.IntegrationResponse;
import com.rootlens.backend.integration.service.IntegrationManagementService;

import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/integrations")
@RequiredArgsConstructor
public class IntegrationManagementController {

    private final IntegrationManagementService managementService;

    // 1. List all integrations
    @GetMapping
    public ResponseEntity<List<IntegrationResponse>> getAll(
            @PathVariable UUID projectId,
            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        return ResponseEntity.ok(
                managementService.getAllIntegrations(
                        projectId,
                        userId
                )
        );
    }

    // 2. Get individual integration
    @GetMapping("/{integrationId}")
    public ResponseEntity<IntegrationResponse> getById(
            @PathVariable UUID projectId,
            @PathVariable UUID integrationId,
            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        return ResponseEntity.ok(
                managementService.getIntegration(
                        projectId,
                        integrationId,
                        userId
                )
        );
    }

    // 3. Verify connection
    @PostMapping("/{integrationId}/verify")
    public ResponseEntity<IntegrationResponse> verify(
            @PathVariable UUID projectId,
            @PathVariable UUID integrationId,
            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        return ResponseEntity.ok(
                managementService.verifyIntegration(
                        projectId,
                        integrationId,
                        userId
                )
        );
    }

    // 4. Enable integration
    @PatchMapping("/{integrationId}/enable")
    public ResponseEntity<IntegrationResponse> enable(
            @PathVariable UUID projectId,
            @PathVariable UUID integrationId,
            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        return ResponseEntity.ok(
                managementService.enableIntegration(
                        projectId,
                        integrationId,
                        userId
                )
        );
    }

    // 5. Disable integration
    @PatchMapping("/{integrationId}/disable")
    public ResponseEntity<IntegrationResponse> disable(
            @PathVariable UUID projectId,
            @PathVariable UUID integrationId,
            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        return ResponseEntity.ok(
                managementService.disableIntegration(
                        projectId,
                        integrationId,
                        userId
                )
        );
    }

    // 6. Delete integration
    @DeleteMapping("/{integrationId}")
    public ResponseEntity<Void> delete(
            @PathVariable UUID projectId,
            @PathVariable UUID integrationId,
            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        managementService.deleteIntegration(
                projectId,
                integrationId,
                userId
        );

        return ResponseEntity.noContent().build();
    }
}