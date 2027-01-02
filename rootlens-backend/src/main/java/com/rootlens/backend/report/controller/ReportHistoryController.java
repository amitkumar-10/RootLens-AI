package com.rootlens.backend.report.controller;

import com.rootlens.backend.agent.enums.ConfidenceLevel;
import com.rootlens.backend.incident.enums.IncidentSeverity;

import com.rootlens.backend.report.dto.ReportHistoryResponse;
import com.rootlens.backend.report.service.ReportHistoryService;

import lombok.RequiredArgsConstructor;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/reports")
@RequiredArgsConstructor
public class ReportHistoryController {

    private final ReportHistoryService reportHistoryService;

    // Retrieve investigation report history
    @GetMapping
    public ResponseEntity<ReportHistoryResponse> getReports(

            @PathVariable UUID projectId,

            @AuthenticationPrincipal Jwt jwt,

            @RequestParam(required = false)
            IncidentSeverity severity,

            @RequestParam(required = false)
            ConfidenceLevel confidence,

            @RequestParam(required = false)
            String search,

            @RequestParam(defaultValue = "0")
            int page,

            @RequestParam(defaultValue = "20")
            int size) {

        UUID userId = UUID.fromString(jwt.getSubject());

        ReportHistoryResponse response =
                reportHistoryService.getReportHistory(

                        projectId,

                        userId,

                        severity,

                        confidence,

                        search,

                        page,

                        size
                );

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(response);
    }
}