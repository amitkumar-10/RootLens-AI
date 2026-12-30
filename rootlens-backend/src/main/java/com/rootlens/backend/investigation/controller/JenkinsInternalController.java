package com.rootlens.backend.investigation.controller;

import com.rootlens.backend.investigation.dto.jenkins.JenkinsBuildResponse;
import com.rootlens.backend.investigation.dto.jenkins.JenkinsBuildDetailsResponse;
import com.rootlens.backend.investigation.dto.jenkins.JenkinsBuildLogsResponse;
import com.rootlens.backend.investigation.service.JenkinsInvestigationService;

import lombok.RequiredArgsConstructor;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/internal/v1/investigations/{incidentId}/jenkins")
@RequiredArgsConstructor
public class JenkinsInternalController {

    private final JenkinsInvestigationService jenkinsInvestigationService;

    // 1. Get recent builds
    @GetMapping("/builds")
    public ResponseEntity<List<JenkinsBuildResponse>> getRecentBuilds(

            @PathVariable UUID incidentId,

            @RequestHeader("X-Project-Id")
            UUID projectId,

            @RequestHeader("X-Claim-Id")
            UUID claimId) {

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(
                        jenkinsInvestigationService.getRecentBuilds(
                                projectId,
                                incidentId,
                                claimId
                        )
                );
    }

    // 2. Get build details
    @GetMapping("/builds/{buildNumber}")
    public ResponseEntity<JenkinsBuildDetailsResponse> getBuildDetails(

            @PathVariable UUID incidentId,

            @PathVariable int buildNumber,

            @RequestHeader("X-Project-Id")
            UUID projectId,

            @RequestHeader("X-Claim-Id")
            UUID claimId) {

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(
                        jenkinsInvestigationService.getBuildDetails(
                                projectId,
                                incidentId,
                                claimId,
                                buildNumber
                        )
                );
    }

    // 3. Get sanitized build logs
    @GetMapping("/builds/{buildNumber}/logs")
    public ResponseEntity<JenkinsBuildLogsResponse> getBuildLogs(

            @PathVariable UUID incidentId,

            @PathVariable int buildNumber,

            @RequestHeader("X-Project-Id")
            UUID projectId,

            @RequestHeader("X-Claim-Id")
            UUID claimId) {

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(
                        jenkinsInvestigationService.getBuildLogs(
                                projectId,
                                incidentId,
                                claimId,
                                buildNumber
                        )
                );
    }
}