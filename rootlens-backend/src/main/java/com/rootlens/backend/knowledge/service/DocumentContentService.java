package com.rootlens.backend.knowledge.service;

import com.rootlens.backend.knowledge.dto.DocumentContentResponse;
import com.rootlens.backend.knowledge.dto.TextContentRequest;
import com.rootlens.backend.knowledge.entity.KnowledgeDocument;
import com.rootlens.backend.knowledge.enums.DocumentSourceType;
import com.rootlens.backend.knowledge.enums.DocumentStatus;
import com.rootlens.backend.knowledge.repository.KnowledgeDocumentRepository;
import com.rootlens.backend.project.service.ProjectAccessService;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DocumentContentService {

    private final KnowledgeDocumentRepository documentRepository;
    private final ProjectAccessService projectAccessService;
    private final DocumentExtractionService extractionService;
    private final TransactionTemplate transactionTemplate;

    // Upload PDF document
    public DocumentContentResponse uploadPdf(
            UUID projectId,
            UUID documentId,
            UUID userId,
            MultipartFile file) {

        Set<DocumentSourceType> allowedTypes =
                Set.of(DocumentSourceType.PDF);

        validateDocument(
                projectId,
                documentId,
                userId,
                allowedTypes
        );

        // Extract outside database transaction
        String content = extractionService.extractPdf(file);

        return saveContent(
                projectId,
                documentId,
                userId,
                content,
                allowedTypes
        );
    }

    // Submit text or runbook
    public DocumentContentResponse submitText(
            UUID projectId,
            UUID documentId,
            UUID userId,
            TextContentRequest request) {

        Set<DocumentSourceType> allowedTypes = Set.of(
                DocumentSourceType.TEXT,
                DocumentSourceType.RUNBOOK
        );

        validateDocument(
                projectId,
                documentId,
                userId,
                allowedTypes
        );

        String content = extractionService.extractText(
                request.content()
        );

        return saveContent(
                projectId,
                documentId,
                userId,
                content,
                allowedTypes
        );
    }

    // Verify ownership and document type
    private void validateDocument(
            UUID projectId,
            UUID documentId,
            UUID userId,
            Set<DocumentSourceType> allowedTypes) {

        projectAccessService.getEditableProject(
                projectId,
                userId
        );

        KnowledgeDocument document = documentRepository
                .findByIdAndProject_Id(documentId, projectId)
                .orElseThrow(this::documentNotFound);

        validateState(document, allowedTypes);
    }

    // Save extracted content
    private DocumentContentResponse saveContent(
            UUID projectId,
            UUID documentId,
            UUID userId,
            String content,
            Set<DocumentSourceType> allowedTypes) {

        return transactionTemplate.execute(transaction -> {

            projectAccessService.getEditableProject(
                    projectId,
                    userId
            );

            KnowledgeDocument document = documentRepository
                    .findForUpdate(documentId, projectId)
                    .orElseThrow(this::documentNotFound);

            // Recheck after acquiring database lock
            validateState(document, allowedTypes);

            document.storeContent(content);

            documentRepository.saveAndFlush(document);

            return new DocumentContentResponse(
                    document.getId(),
                    projectId,
                    document.getTitle(),
                    document.getStatus(),
                    content.length(),
                    document.hasContent()
            );
        });
    }

    // Prevent duplicate content submission
    private void validateState(
            KnowledgeDocument document,
            Set<DocumentSourceType> allowedTypes) {

        if (!allowedTypes.contains(document.getSourceType())) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid document source type"
            );
        }

        if (document.getStatus() != DocumentStatus.PENDING) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Document is not pending"
            );
        }

        if (document.hasContent()) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Document content already exists"
            );
        }
    }

    private ResponseStatusException documentNotFound() {

        return new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Knowledge document not found"
        );
    }
}