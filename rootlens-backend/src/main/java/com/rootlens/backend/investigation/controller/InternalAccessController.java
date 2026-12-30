package com.rootlens.backend.investigation.controller;

import com.rootlens.backend.integration.enums.IntegrationType;
import com.rootlens.backend.investigation.service.InvestigationIntegrationService;

import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/internal/v1/investigations")
@RequiredArgsConstructor
public class InternalAccessController {

    private final InvestigationIntegrationService integrationService;

    @PostMapping("/{incidentId}/access/{type}")
    public ResponseEntity<Void> validateAccess(

            @PathVariable UUID incidentId,

            @PathVariable IntegrationType type,

            @RequestHeader("X-Project-Id")
            UUID projectId,

            @RequestHeader("X-Claim-Id")
            UUID claimId) {

        integrationService.getIntegration(
                projectId,
                incidentId,
                claimId,
                type
        );

        return ResponseEntity.noContent().build();
    }
}