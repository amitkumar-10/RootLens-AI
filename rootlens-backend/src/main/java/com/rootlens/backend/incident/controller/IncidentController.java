package com.rootlens.backend.incident.controller;

import com.rootlens.backend.incident.dto.IncidentPageResponse;
import com.rootlens.backend.incident.dto.IncidentResponse;
import com.rootlens.backend.incident.enums.IncidentSeverity;
import com.rootlens.backend.incident.enums.IncidentStatus;
import com.rootlens.backend.incident.enums.InvestigationStatus;
import com.rootlens.backend.incident.service.IncidentLifecycleService;
import com.rootlens.backend.incident.service.IncidentService;

import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/incidents")
@RequiredArgsConstructor
public class IncidentController {

    private final IncidentService incidentService;
    private final IncidentLifecycleService incidentLifecycleService;

    // 1. Get incident history
    @GetMapping
    public ResponseEntity<IncidentPageResponse> getAllIncidents(

            @PathVariable UUID projectId,

            @RequestParam(required = false)
            IncidentStatus status,

            @RequestParam(required = false)
            IncidentSeverity severity,

            @RequestParam(required = false)
            InvestigationStatus investigationStatus,

            @RequestParam(defaultValue = "0")
            int page,

            @RequestParam(defaultValue = "20")
            int size,

            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        return ResponseEntity.ok(
                incidentService.getAllIncidents(
                        projectId,
                        userId,
                        status,
                        severity,
                        investigationStatus,
                        page,
                        size
                )
        );
    }

    // 2. Get incident details
    @GetMapping("/{incidentId}")
    public ResponseEntity<IncidentResponse> getIncidentById(

            @PathVariable UUID projectId,
            @PathVariable UUID incidentId,
            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        return ResponseEntity.ok(
                incidentService.getIncidentById(
                        projectId,
                        incidentId,
                        userId
                )
        );
    }

    // 3. Acknowledge incident
    @PatchMapping("/{incidentId}/acknowledge")
    public ResponseEntity<Void> acknowledgeIncident(

            @PathVariable UUID projectId,
            @PathVariable UUID incidentId,
            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        incidentLifecycleService.acknowledgeIncident(
                projectId,
                incidentId,
                userId
        );

        return ResponseEntity.noContent().build();
    }

    // 4. Resolve incident
    @PatchMapping("/{incidentId}/resolve")
    public ResponseEntity<Void> resolveIncident(

            @PathVariable UUID projectId,
            @PathVariable UUID incidentId,
            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        incidentLifecycleService.resolveIncident(
                projectId,
                incidentId,
                userId
        );

        return ResponseEntity.noContent().build();
    }

    // 5. Close incident
    @PatchMapping("/{incidentId}/close")
    public ResponseEntity<Void> closeIncident(

            @PathVariable UUID projectId,
            @PathVariable UUID incidentId,
            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        incidentLifecycleService.closeIncident(
                projectId,
                incidentId,
                userId
        );

        return ResponseEntity.noContent().build();
    }

    // 6. Retry failed AI investigation
    @PostMapping("/{incidentId}/retry")
    public ResponseEntity<Void> retryInvestigation(

            @PathVariable UUID projectId,
            @PathVariable UUID incidentId,
            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        incidentLifecycleService.retryInvestigation(
                projectId,
                incidentId,
                userId
        );

        return ResponseEntity.accepted().build();
    }
}