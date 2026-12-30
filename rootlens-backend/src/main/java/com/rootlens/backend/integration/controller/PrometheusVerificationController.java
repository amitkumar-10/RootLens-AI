package com.rootlens.backend.integration.controller;

import com.rootlens.backend.investigation.service.PrometheusInvestigationService;

import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/integrations")
@RequiredArgsConstructor
public class PrometheusVerificationController {

    private final PrometheusInvestigationService prometheusService;

    @PostMapping("/prometheus/verify-target")
    public ResponseEntity<Void> verifyPrometheus(

            @PathVariable UUID projectId,

            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        prometheusService.verifyConnection(
                projectId,
                userId
        );

        return ResponseEntity.noContent().build();
    }
}