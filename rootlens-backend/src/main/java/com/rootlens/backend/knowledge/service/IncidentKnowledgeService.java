package com.rootlens.backend.knowledge.service;

import com.rootlens.backend.incident.entity.Incident;
import com.rootlens.backend.incident.enums.IncidentStatus;
import com.rootlens.backend.incident.repository.IncidentRepository;

import com.rootlens.backend.knowledge.dto.IncidentResolutionRequest;
import com.rootlens.backend.knowledge.entity.KnowledgeDocument;
import com.rootlens.backend.knowledge.enums.DocumentSourceType;
import com.rootlens.backend.knowledge.enums.DocumentStatus;
import com.rootlens.backend.knowledge.repository.KnowledgeDocumentRepository;

import com.rootlens.backend.project.entity.Project;
import com.rootlens.backend.project.service.ProjectAccessService;

import com.rootlens.backend.rag.dto.DocumentIndexingResponse;
import com.rootlens.backend.rag.dto.SemanticSearchResult;
import com.rootlens.backend.rag.repository.KnowledgeChunkRepository;
import com.rootlens.backend.rag.service.DocumentIndexingService;
import com.rootlens.backend.rag.service.EmbeddingService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class IncidentKnowledgeService {

    private final IncidentRepository incidentRepository;

    private final KnowledgeDocumentRepository documentRepository;

    private final KnowledgeChunkRepository chunkRepository;

    private final ProjectAccessService projectAccessService;

    private final DocumentIndexingService indexingService;

    private final EmbeddingService embeddingService;

    private final TransactionTemplate transactionTemplate;

    @Value("${app.rag.search.minimum-similarity:0.0}")
    private double minimumSimilarity;

    // 1. Save verified incident resolution
    public DocumentIndexingResponse saveResolution(

            UUID projectId,

            UUID incidentId,

            UUID userId,

            IncidentResolutionRequest request) {

        validateResolution(request);

        UUID documentId = Objects.requireNonNull(

                transactionTemplate.execute(transaction -> {

                    Project project =
                            projectAccessService.getEditableProject(
                                    projectId,
                                    userId
                            );

                    Incident incident = incidentRepository
                            .findByIdForUpdate(incidentId)
                            .filter(value ->
                                    value.getProject()
                                            .getId()
                                            .equals(projectId)
                            )
                            .orElseThrow(this::incidentNotFound);

                    // Only resolved incidents are eligible
                    if (incident.getStatus()
                            != IncidentStatus.RESOLVED) {

                        throw new ResponseStatusException(
                                HttpStatus.CONFLICT,
                                "Incident must be resolved first"
                        );
                    }

                    String sourceName =
                            "incident:" + incidentId;

                    // Prevent duplicate resolutions
                    Optional<KnowledgeDocument> existing =
                            documentRepository
                                    .findByProject_IdAndSourceTypeAndSourceName(
                                            projectId,
                                            DocumentSourceType
                                                    .INCIDENT_RESOLUTION,
                                            sourceName
                                    );

                    if (existing.isPresent()) {

                        KnowledgeDocument document =
                                existing.get();

                        if (document.getStatus()
                                == DocumentStatus.COMPLETED) {

                            throw new ResponseStatusException(
                                    HttpStatus.CONFLICT,
                                    "Incident resolution already indexed"
                            );
                        }

                        // Compare stored content before retrying
                        String expectedContent =
                                buildResolutionContent(
                                        incident,
                                        request
                                );

                        if (!expectedContent.equals(
                                document.readContent())) {

                            throw new ResponseStatusException(
                                    HttpStatus.CONFLICT,
                                    "A different resolution already exists"
                            );
                        }

                        return document.getId();
                    }

                    // Prepare historical knowledge
                    String content = buildResolutionContent(
                            incident,
                            request
                    );

                    String title =
                            "Incident Resolution - "
                                    + incident.getTitle();

                    if (title.length() > 255) {
                        title = title.substring(0, 255);
                    }

                    KnowledgeDocument document =
                            new KnowledgeDocument(

                                    project,

                                    title,

                                    DocumentSourceType
                                            .INCIDENT_RESOLUTION,

                                    sourceName
                            );

                    document.storeContent(content);

                    KnowledgeDocument savedDocument =
                            documentRepository.saveAndFlush(
                                    document
                            );

                    log.info(
                            "Incident resolution saved: {}",
                            incidentId
                    );

                    return savedDocument.getId();
                })
        );

        // Generate embeddings outside the database transaction
        return indexingService.indexDocument(

                projectId,

                documentId,

                userId
        );
    }

    // 2. Search similar historical incidents
    public List<SemanticSearchResult> searchHistory(

            UUID projectId,

            UUID userId,

            String query,

            int topK) {

        projectAccessService.getOwnedProject(
                projectId,
                userId
        );

        if (query == null
                || query.strip().length() < 3
                || query.length() > 4000) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid historical search query"
            );
        }

        if (topK < 1 || topK > 10) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "TopK must be between 1 and 10"
            );
        }

        float[] embedding;

        try {

            embedding = embeddingService.embedQuery(
                    query.strip()
            );

        } catch (IllegalStateException ex) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Unable to generate search embedding"
            );
        }

        return chunkRepository.searchHistoricalIncidents(

                projectId,

                embedding,

                embeddingService.getModel(),

                topK,

                minimumSimilarity
        );
    }

    // 3. Prepare incident resolution content
    private String buildResolutionContent(

            Incident incident,

            IncidentResolutionRequest request) {

        String preventiveActions =
                request.preventiveActions() == null
                        || request.preventiveActions().isBlank()

                        ? "No preventive actions provided"

                        : request.preventiveActions().strip();

        return """
                Historical Incident Resolution

                Incident Title:
                %s

                Affected Service:
                %s

                Severity:
                %s

                Incident Description:
                %s

                Verified Root Cause:
                %s

                Applied Resolution:
                %s

                Preventive Actions:
                %s
                """.formatted(

                incident.getTitle(),

                Objects.toString(
                        incident.getServiceName(),
                        "Unknown"
                ),

                incident.getSeverity(),

                Objects.toString(
                        incident.getDescription(),
                        "No description"
                ),

                request.rootCause().strip(),

                request.resolution().strip(),

                preventiveActions
        );
    }

    // 4. Validate developer confirmation
    private void validateResolution(
            IncidentResolutionRequest request) {

        if (!request.verified()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Resolution verification is required"
            );
        }

        if (request.rootCause().strip().length() < 10
                || request.resolution().strip().length() < 10) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Provide a meaningful root cause and resolution"
            );
        }
    }

    private ResponseStatusException incidentNotFound() {

        return new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Incident not found"
        );
    }
}