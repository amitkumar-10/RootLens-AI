package com.rootlens.backend.knowledge.controller;

import com.rootlens.backend.knowledge.dto.DocumentContentResponse;
import com.rootlens.backend.knowledge.dto.TextContentRequest;
import com.rootlens.backend.knowledge.service.DocumentContentService;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/knowledge")
@RequiredArgsConstructor
public class DocumentContentController {

    private final DocumentContentService contentService;

    // Upload PDF
    @PostMapping(
            value = "/{documentId}/pdf",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public ResponseEntity<DocumentContentResponse> uploadPdf(
            @PathVariable UUID projectId,
            @PathVariable UUID documentId,
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam("file") MultipartFile file) {

        UUID userId = UUID.fromString(jwt.getSubject());

        return ResponseEntity.ok(
                contentService.uploadPdf(
                        projectId,
                        documentId,
                        userId,
                        file
                )
        );
    }

    // Submit plain text or runbook
    @PostMapping(
            value = "/{documentId}/text",
            consumes = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<DocumentContentResponse> submitText(
            @PathVariable UUID projectId,
            @PathVariable UUID documentId,
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody TextContentRequest request) {

        UUID userId = UUID.fromString(jwt.getSubject());

        return ResponseEntity.ok(
                contentService.submitText(
                        projectId,
                        documentId,
                        userId,
                        request
                )
        );
    }
}