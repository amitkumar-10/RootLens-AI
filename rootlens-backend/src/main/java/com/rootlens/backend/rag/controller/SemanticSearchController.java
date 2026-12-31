package com.rootlens.backend.rag.controller;

import com.rootlens.backend.rag.dto.SemanticSearchRequest;
import com.rootlens.backend.rag.dto.SemanticSearchResponse;
import com.rootlens.backend.rag.service.SemanticSearchService;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/knowledge")
@RequiredArgsConstructor
public class SemanticSearchController {

    private final SemanticSearchService semanticSearchService;

    // Search project knowledge using semantic similarity
    @PostMapping("/search")
    public ResponseEntity<SemanticSearchResponse> search(

            @PathVariable UUID projectId,

            @AuthenticationPrincipal Jwt jwt,

            @Valid @RequestBody SemanticSearchRequest request) {

        UUID userId = UUID.fromString(jwt.getSubject());

        SemanticSearchResponse response =
                semanticSearchService.search(

                        projectId,

                        userId,

                        request
                );

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(response);
    }
}