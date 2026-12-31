package com.rootlens.backend.knowledge.controller;

import com.rootlens.backend.knowledge.dto.IncidentResolutionRequest;
import com.rootlens.backend.knowledge.service.IncidentKnowledgeService;

import com.rootlens.backend.rag.dto.DocumentIndexingResponse;
import com.rootlens.backend.rag.dto.SemanticSearchRequest;
import com.rootlens.backend.rag.dto.SemanticSearchResult;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}")
@RequiredArgsConstructor
public class IncidentKnowledgeController {

    private final IncidentKnowledgeService incidentKnowledgeService;

    // Save verified incident resolution
    @PostMapping("/incidents/{incidentId}/resolution")
    public ResponseEntity<DocumentIndexingResponse> saveResolution(

            @PathVariable UUID projectId,

            @PathVariable UUID incidentId,

            @AuthenticationPrincipal Jwt jwt,

            @Valid @RequestBody IncidentResolutionRequest request) {

        UUID userId = UUID.fromString(jwt.getSubject());

        DocumentIndexingResponse response =
                incidentKnowledgeService.saveResolution(

                        projectId,

                        incidentId,

                        userId,

                        request
                );

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(response);
    }

    // Retrieve similar historical incidents
    @PostMapping("/knowledge/history/search")
    public ResponseEntity<List<SemanticSearchResult>> searchHistory(

            @PathVariable UUID projectId,

            @AuthenticationPrincipal Jwt jwt,

            @Valid @RequestBody SemanticSearchRequest request) {

        UUID userId = UUID.fromString(jwt.getSubject());

        int topK = request.topK() == null
                ? 3
                : request.topK();

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(

                        incidentKnowledgeService.searchHistory(

                                projectId,

                                userId,

                                request.query(),

                                topK
                        )
                );
    }
}