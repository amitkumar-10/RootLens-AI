package com.rootlens.backend.agent.controller;

import com.rootlens.backend.agent.dto.InvestigationExecutionResponse;
import com.rootlens.backend.agent.service.ManualInvestigationService;

import lombok.RequiredArgsConstructor;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/incidents")
@RequiredArgsConstructor
public class InvestigationAgentController {

    private final ManualInvestigationService investigationService;

    // Execute AI investigation
    @PostMapping("/{incidentId}/investigate")
    public ResponseEntity<InvestigationExecutionResponse>
    investigate(

            @PathVariable UUID projectId,

            @PathVariable UUID incidentId,

            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        InvestigationExecutionResponse response =
                investigationService.investigate(
                        projectId,
                        incidentId,
                        userId
                );

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(response);
    }
}