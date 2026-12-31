package com.rootlens.backend.rag.service;

import com.rootlens.backend.knowledge.entity.KnowledgeDocument;
import com.rootlens.backend.knowledge.enums.DocumentStatus;
import com.rootlens.backend.knowledge.repository.KnowledgeDocumentRepository;

import com.rootlens.backend.project.service.ProjectAccessService;

import com.rootlens.backend.rag.dto.DocumentChunk;
import com.rootlens.backend.rag.dto.DocumentIndexingResponse;
import com.rootlens.backend.rag.dto.EmbeddedChunk;
import com.rootlens.backend.rag.repository.KnowledgeChunkRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentIndexingService {

    private final KnowledgeDocumentRepository documentRepository;
    private final KnowledgeChunkRepository chunkRepository;
    private final DocumentChunkingService chunkingService;
    private final EmbeddingService embeddingService;
    private final ProjectAccessService projectAccessService;
    private final TransactionTemplate transactionTemplate;

    @Value("${app.rag.indexing-timeout-seconds:1800}")
    private long timeoutSeconds;

    // Main indexing operation
    public DocumentIndexingResponse indexDocument(
            UUID projectId,
            UUID documentId,
            UUID userId) {

        long startTime = System.nanoTime();

        // Claim document inside a short transaction
        IndexingJob job = claimDocument(
                projectId,
                documentId,
                userId
        );

        try {

            log.info(
                    "Document indexing started: {}",
                    documentId
            );

            // Split extracted content
            List<DocumentChunk> chunks =
                    chunkingService.split(job.content());

            log.info(
                    "Generated {} chunks for document: {}",
                    chunks.size(),
                    documentId
            );

            List<EmbeddedChunk> embeddedChunks =
                    new ArrayList<>();

            // Generate embeddings outside database transaction
            for (DocumentChunk chunk : chunks) {

                checkDeadline(job);

                float[] embedding =
                        embeddingService.embedDocument(
                                job.title(),
                                chunk.content()
                        );

                EmbeddedChunk embeddedChunk =
                        new EmbeddedChunk(
                                chunk.chunkIndex(),
                                chunk.content(),
                                embedding,
                                embeddingService.getModel()
                        );

                embeddedChunks.add(embeddedChunk);

                log.info(
                        "Embedded chunk {}/{} for document: {}",
                        chunk.chunkIndex() + 1,
                        chunks.size(),
                        documentId
                );
            }

            checkDeadline(job);

            // Save vectors and complete document atomically
            return completeIndexing(
                    job,
                    userId,
                    embeddedChunks,
                    startTime
            );

        } catch (ResponseStatusException ex) {

            markFailed(job);

            throw ex;

        } catch (IllegalArgumentException ex) {

            markFailed(job);

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Document could not be chunked"
            );

        } catch (RuntimeException ex) {

            markFailed(job);

            log.error(
                    "Document indexing failed: {}, error type: {}",
                    documentId,
                    ex.getClass().getSimpleName()
            );

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Document indexing failed"
            );
        }
    }

    // Claim document for processing
    private IndexingJob claimDocument(
            UUID projectId,
            UUID documentId,
            UUID userId) {

        return Objects.requireNonNull(
                transactionTemplate.execute(transaction -> {

                    projectAccessService.getEditableProject(
                            projectId,
                            userId
                    );

                    KnowledgeDocument document =
                            documentRepository
                                    .findForUpdate(
                                            documentId,
                                            projectId
                                    )
                                    .orElseThrow(
                                            this::documentNotFound
                                    );

                    if (!document.hasContent()) {

                        throw new ResponseStatusException(
                                HttpStatus.BAD_REQUEST,
                                "Upload document content first"
                        );
                    }

                    if (document.getStatus()
                            == DocumentStatus.COMPLETED) {

                        throw new ResponseStatusException(
                                HttpStatus.CONFLICT,
                                "Document is already indexed"
                        );
                    }

                    if (document.getStatus()
                            == DocumentStatus.PROCESSING) {

                        Instant startedAt =
                                document.getProcessingStartedAt();

                        boolean timedOut =
                                startedAt == null
                                        || startedAt.plusSeconds(
                                        timeoutSeconds
                                ).isBefore(Instant.now());

                        if (!timedOut) {

                            throw new ResponseStatusException(
                                    HttpStatus.CONFLICT,
                                    "Document indexing is already running"
                            );
                        }

                        // Recover abandoned processing
                        document.failProcessing();
                    }

                    document.startProcessing();

                    documentRepository.saveAndFlush(document);

                    return new IndexingJob(
                            document.getId(),
                            projectId,
                            document.getProcessingClaimId(),
                            document.getTitle(),
                            document.readContent(),
                            document.getProcessingStartedAt()
                                    .plusSeconds(timeoutSeconds)
                    );
                })
        );
    }

    // Persist all embeddings in one transaction
    private DocumentIndexingResponse completeIndexing(
            IndexingJob job,
            UUID userId,
            List<EmbeddedChunk> chunks,
            long startTime) {

        return Objects.requireNonNull(
                transactionTemplate.execute(transaction -> {

                    projectAccessService.getEditableProject(
                            job.projectId(),
                            userId
                    );

                    KnowledgeDocument document =
                            documentRepository
                                    .findForUpdate(
                                            job.documentId(),
                                            job.projectId()
                                    )
                                    .orElseThrow(
                                            this::documentNotFound
                                    );

                    verifyClaim(document, job);

                    checkDeadline(job);

                    // Clean any previous incomplete data
                    chunkRepository.deleteByDocumentId(
                            job.projectId(),
                            job.documentId()
                    );

                    // Store embeddings
                    chunkRepository.saveAll(
                            job.projectId(),
                            job.documentId(),
                            chunks
                    );

                    long storedCount =
                            chunkRepository.countByDocumentId(
                                    job.projectId(),
                                    job.documentId()
                            );

                    if (storedCount != chunks.size()) {

                        throw new IllegalStateException(
                                "Stored chunk count mismatch"
                        );
                    }

                    document.completeProcessing(chunks.size());

                    documentRepository.saveAndFlush(document);

                    long executionTime =
                            (System.nanoTime() - startTime)
                                    / 1_000_000;

                    return new DocumentIndexingResponse(
                            document.getId(),
                            job.projectId(),
                            document.getTitle(),
                            document.getStatus(),
                            chunks.size(),
                            embeddingService.getModel(),
                            chunks.get(0).embedding().length,
                            executionTime
                    );
                })
        );
    }

    // Mark failed indexing safely
    private void markFailed(IndexingJob job) {

        try {

            transactionTemplate.executeWithoutResult(
                    transaction -> {

                        documentRepository
                                .findForUpdate(
                                        job.documentId(),
                                        job.projectId()
                                )
                                .filter(document ->
                                        document.getStatus()
                                                == DocumentStatus.PROCESSING
                                )
                                .filter(document ->
                                        job.claimId().equals(
                                                document
                                                        .getProcessingClaimId()
                                        )
                                )
                                .ifPresent(document -> {

                                    document.failProcessing();

                                    documentRepository.save(
                                            document
                                    );
                                });
                    }
            );

        } catch (RuntimeException ex) {

            log.error(
                    "Unable to record indexing failure: {}",
                    job.documentId()
            );
        }
    }

    // Verify current processing ownership
    private void verifyClaim(
            KnowledgeDocument document,
            IndexingJob job) {

        if (document.getStatus()
                != DocumentStatus.PROCESSING

                || !job.claimId().equals(
                document.getProcessingClaimId()
        )) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Document processing claim expired"
            );
        }
    }

    // Prevent processing beyond the allowed duration
    private void checkDeadline(IndexingJob job) {

        if (!Instant.now().isBefore(job.deadline())) {

            throw new ResponseStatusException(
                    HttpStatus.REQUEST_TIMEOUT,
                    "Document indexing timed out"
            );
        }
    }

    private ResponseStatusException documentNotFound() {

        return new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Knowledge document not found"
        );
    }

    // Internal processing context
    private record IndexingJob(

            UUID documentId,

            UUID projectId,

            UUID claimId,

            String title,

            String content,

            Instant deadline

    ) {}
}