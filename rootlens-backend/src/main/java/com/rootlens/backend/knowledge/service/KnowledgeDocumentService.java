package com.rootlens.backend.knowledge.service;

import com.rootlens.backend.knowledge.dto.KnowledgeDocumentRequest;
import com.rootlens.backend.knowledge.dto.KnowledgeDocumentResponse;
import com.rootlens.backend.knowledge.entity.KnowledgeDocument;
import com.rootlens.backend.knowledge.enums.DocumentSourceType;
import com.rootlens.backend.knowledge.enums.DocumentStatus;
import com.rootlens.backend.knowledge.repository.KnowledgeDocumentRepository;

import com.rootlens.backend.project.entity.Project;
import com.rootlens.backend.project.service.ProjectAccessService;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class KnowledgeDocumentService {

    private final KnowledgeDocumentRepository documentRepository;
    private final ProjectAccessService projectAccessService;

    // 1. Register document metadata
    @Transactional
    public KnowledgeDocumentResponse createDocument(
            UUID projectId,
            UUID userId,
            KnowledgeDocumentRequest request) {

        Project project = projectAccessService
                .getEditableProject(projectId, userId);

        String title = request.title().strip();

        if (title.length() < 3) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Document title is too short"
            );
        }

        // Historical resolutions require a separate verification flow
        if (request.sourceType()
                == DocumentSourceType.INCIDENT_RESOLUTION) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Incident resolutions require verification"
            );
        }

        String sourceName = request.sourceName() == null
                ? null
                : request.sourceName().strip();

        KnowledgeDocument document = new KnowledgeDocument(
                project,
                title,
                request.sourceType(),
                sourceName
        );

        KnowledgeDocument savedDocument =
                documentRepository.saveAndFlush(document);

        return mapToResponse(savedDocument);
    }

    // 2. Retrieve project documents
    @Transactional(readOnly = true)
    public Page<KnowledgeDocumentResponse> getAllDocuments(
            UUID projectId,
            UUID userId,
            DocumentStatus status,
            int page,
            int size) {

        projectAccessService.getOwnedProject(
                projectId,
                userId
        );

        if (page < 0 || size < 1 || size > 100) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid pagination parameters"
            );
        }

        Pageable pageable = PageRequest.of(page, size);

        Page<KnowledgeDocument> documents;

        if (status != null) {

            documents = documentRepository
                    .findAllByProject_IdAndStatusOrderByCreatedAtDesc(
                            projectId,
                            status,
                            pageable
                    );

        } else {

            documents = documentRepository
                    .findAllByProject_IdOrderByCreatedAtDesc(
                            projectId,
                            pageable
                    );
        }

        return documents.map(this::mapToResponse);
    }

    // 3. Retrieve a specific document
    @Transactional(readOnly = true)
    public KnowledgeDocumentResponse getDocumentById(
            UUID projectId,
            UUID documentId,
            UUID userId) {

        projectAccessService.getOwnedProject(
                projectId,
                userId
        );

        KnowledgeDocument document = documentRepository
                .findByIdAndProject_Id(documentId, projectId)
                .orElseThrow(this::documentNotFound);

        return mapToResponse(document);
    }

    // 4. Delete document
    @Transactional
    public void deleteDocument(
            UUID projectId,
            UUID documentId,
            UUID userId) {

        projectAccessService.getEditableProject(
                projectId,
                userId
        );

        KnowledgeDocument document = documentRepository
                .findForUpdate(documentId, projectId)
                .orElseThrow(this::documentNotFound);

        if (document.getStatus() == DocumentStatus.PROCESSING) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Cannot delete a document while processing"
            );
        }

        documentRepository.delete(document);
    }

    // 5. Document not found exception
    private ResponseStatusException documentNotFound() {

        return new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Knowledge document not found"
        );
    }

    // 6. Convert entity into response
    private KnowledgeDocumentResponse mapToResponse(
            KnowledgeDocument document) {

        return new KnowledgeDocumentResponse(
                document.getId(),
                document.getProject().getId(),
                document.getTitle(),
                document.getSourceType(),
                document.getSourceName(),
                document.getStatus(),
                document.getChunkCount(),
                document.getCreatedAt(),
                document.getUpdatedAt()
        );
    }
}