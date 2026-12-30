package com.rootlens.backend.investigation.controller;

import com.rootlens.backend.investigation.dto.loki.LokiLogResponse;
import com.rootlens.backend.investigation.dto.loki.LokiErrorFrequencyResponse;
import com.rootlens.backend.investigation.service.LokiInvestigationService;

import lombok.RequiredArgsConstructor;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/internal/v1/investigations/{incidentId}/loki")
@RequiredArgsConstructor
public class LokiInternalController {

    private final LokiInvestigationService lokiService;

    // 1. Application logs
    @GetMapping("/logs")
    public ResponseEntity<LokiLogResponse> getApplicationLogs(

            @PathVariable UUID incidentId,

            @RequestHeader("X-Project-Id")
            UUID projectId,

            @RequestHeader("X-Claim-Id")
            UUID claimId) {

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(
                        lokiService.getApplicationLogs(
                                projectId,
                                incidentId,
                                claimId
                        )
                );
    }

    // 2. Exception logs
    @GetMapping("/exceptions")
    public ResponseEntity<LokiLogResponse> getExceptionLogs(

            @PathVariable UUID incidentId,

            @RequestHeader("X-Project-Id")
            UUID projectId,

            @RequestHeader("X-Claim-Id")
            UUID claimId) {

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(
                        lokiService.getExceptionLogs(
                                projectId,
                                incidentId,
                                claimId
                        )
                );
    }

    // 3. Error frequency
    @GetMapping("/error-frequency")
    public ResponseEntity<LokiErrorFrequencyResponse>
    getErrorFrequency(

            @PathVariable UUID incidentId,

            @RequestHeader("X-Project-Id")
            UUID projectId,

            @RequestHeader("X-Claim-Id")
            UUID claimId) {

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(
                        lokiService.getErrorFrequency(
                                projectId,
                                incidentId,
                                claimId
                        )
                );
    }
}