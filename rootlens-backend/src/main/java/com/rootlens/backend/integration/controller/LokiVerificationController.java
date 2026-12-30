package com.rootlens.backend.integration.controller;

import com.rootlens.backend.investigation.service.LokiInvestigationService;

import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/integrations")
@RequiredArgsConstructor
public class LokiVerificationController {

    private final LokiInvestigationService lokiService;

    @PostMapping("/loki/verify-target")
    public ResponseEntity<Void> verifyLoki(

            @PathVariable UUID projectId,

            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        lokiService.verifyConnection(
                projectId,
                userId
        );

        return ResponseEntity.noContent().build();
    }
}