package com.rootlens.backend.knowledge.controller;

import com.rootlens.backend.knowledge.dto.KnowledgeDocumentRequest;
import com.rootlens.backend.knowledge.dto.KnowledgeDocumentResponse;
import com.rootlens.backend.knowledge.enums.DocumentStatus;
import com.rootlens.backend.knowledge.service.KnowledgeDocumentService;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/knowledge")
@RequiredArgsConstructor
public class KnowledgeDocumentController {

    private final KnowledgeDocumentService documentService;

    // Register document
    @PostMapping
    public ResponseEntity<KnowledgeDocumentResponse> createDocument(
            @PathVariable UUID projectId,
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody KnowledgeDocumentRequest request) {

        UUID userId = UUID.fromString(jwt.getSubject());

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(documentService.createDocument(
                        projectId,
                        userId,
                        request
                ));
    }

    // Get all documents
    @GetMapping
    public ResponseEntity<Page<KnowledgeDocumentResponse>>
    getAllDocuments(
            @PathVariable UUID projectId,
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) DocumentStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        UUID userId = UUID.fromString(jwt.getSubject());

        return ResponseEntity.ok(
                documentService.getAllDocuments(
                        projectId,
                        userId,
                        status,
                        page,
                        size
                )
        );
    }

    // Get document by ID
    @GetMapping("/{documentId}")
    public ResponseEntity<KnowledgeDocumentResponse> getDocument(
            @PathVariable UUID projectId,
            @PathVariable UUID documentId,
            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        return ResponseEntity.ok(
                documentService.getDocumentById(
                        projectId,
                        documentId,
                        userId
                )
        );
    }

    // Delete document
    @DeleteMapping("/{documentId}")
    public ResponseEntity<Void> deleteDocument(
            @PathVariable UUID projectId,
            @PathVariable UUID documentId,
            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        documentService.deleteDocument(
                projectId,
                documentId,
                userId
        );

        return ResponseEntity.noContent().build();
    }
}