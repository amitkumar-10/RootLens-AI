package com.rootlens.backend.report.controller;

import com.rootlens.backend.report.dto.InvestigationReportResponse;
import com.rootlens.backend.report.service.InvestigationReportService;

import lombok.RequiredArgsConstructor;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/incidents")
@RequiredArgsConstructor
public class InvestigationReportController {

    private final InvestigationReportService reportService;

    // Retrieve investigation report
    @GetMapping("/{incidentId}/report")
    public ResponseEntity<InvestigationReportResponse> getReport(

            @PathVariable UUID projectId,

            @PathVariable UUID incidentId,

            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        InvestigationReportResponse response =
                reportService.getReport(

                        projectId,

                        incidentId,

                        userId
                );

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(response);
    }
}