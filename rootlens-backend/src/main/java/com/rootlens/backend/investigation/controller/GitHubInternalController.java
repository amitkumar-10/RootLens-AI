package com.rootlens.backend.investigation.controller;

import com.rootlens.backend.investigation.dto.github.GitHubChangedFileResponse;
import com.rootlens.backend.investigation.dto.github.GitHubCommitDetailsResponse;
import com.rootlens.backend.investigation.dto.github.GitHubCommitResponse;

import com.rootlens.backend.investigation.service.GitHubInvestigationService;

import lombok.RequiredArgsConstructor;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/internal/v1/investigations/{incidentId}/github")
@RequiredArgsConstructor
public class GitHubInternalController {

    private final GitHubInvestigationService gitHubInvestigationService;

    // 1. Get recent commits
    @GetMapping("/commits")
    public ResponseEntity<List<GitHubCommitResponse>> getRecentCommits(

            @PathVariable UUID incidentId,

            @RequestHeader("X-Project-Id")
            UUID projectId,

            @RequestHeader("X-Claim-Id")
            UUID claimId) {

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(
                        gitHubInvestigationService.getRecentCommits(
                                projectId,
                                incidentId,
                                claimId
                        )
                );
    }

    // 2. Get commit details
    @GetMapping("/commits/{sha}")
    public ResponseEntity<GitHubCommitDetailsResponse> getCommitDetails(

            @PathVariable UUID incidentId,

            @PathVariable String sha,

            @RequestHeader("X-Project-Id")
            UUID projectId,

            @RequestHeader("X-Claim-Id")
            UUID claimId) {

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(
                        gitHubInvestigationService.getCommitDetails(
                                projectId,
                                incidentId,
                                claimId,
                                sha
                        )
                );
    }

    // 3. Get changed files
    @GetMapping("/commits/{sha}/files")
    public ResponseEntity<List<GitHubChangedFileResponse>> getChangedFiles(

            @PathVariable UUID incidentId,

            @PathVariable String sha,

            @RequestHeader("X-Project-Id")
            UUID projectId,

            @RequestHeader("X-Claim-Id")
            UUID claimId) {

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(
                        gitHubInvestigationService.getChangedFiles(
                                projectId,
                                incidentId,
                                claimId,
                                sha
                        )
                );
    }
}