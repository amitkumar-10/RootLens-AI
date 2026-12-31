package com.rootlens.backend.rag.controller;

import com.rootlens.backend.rag.dto.DocumentIndexingResponse;
import com.rootlens.backend.rag.service.DocumentIndexingService;

import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/knowledge")
@RequiredArgsConstructor
public class DocumentIndexingController {

    private final DocumentIndexingService indexingService;

    // Generate embeddings and store vectors
    @PostMapping("/{documentId}/index")
    public ResponseEntity<DocumentIndexingResponse> indexDocument(

            @PathVariable UUID projectId,

            @PathVariable UUID documentId,

            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        DocumentIndexingResponse response =
                indexingService.indexDocument(
                        projectId,
                        documentId,
                        userId
                );

        return ResponseEntity.ok(response);
    }
}