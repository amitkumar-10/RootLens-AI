package com.rootlens.backend.rag.service;

import com.rootlens.backend.project.service.ProjectAccessService;

import com.rootlens.backend.rag.dto.SemanticSearchRequest;
import com.rootlens.backend.rag.dto.SemanticSearchResponse;
import com.rootlens.backend.rag.dto.SemanticSearchResult;

import com.rootlens.backend.rag.repository.KnowledgeChunkRepository;

import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Slf4j
@Service
public class SemanticSearchService {

    private final KnowledgeChunkRepository chunkRepository;

    private final EmbeddingService embeddingService;

    private final ProjectAccessService projectAccessService;

    private final int defaultTopK;

    private final double minimumSimilarity;

    public SemanticSearchService(

            KnowledgeChunkRepository chunkRepository,

            EmbeddingService embeddingService,

            ProjectAccessService projectAccessService,

            @Value("${app.rag.search.top-k:5}")
            int defaultTopK,

            @Value("${app.rag.search.minimum-similarity:0.0}")
            double minimumSimilarity) {

        if (defaultTopK < 1 || defaultTopK > 10) {

            throw new IllegalArgumentException(
                    "Default TopK must be between 1 and 10"
            );
        }

        if (!Double.isFinite(minimumSimilarity)
                || minimumSimilarity < -1
                || minimumSimilarity > 1) {

            throw new IllegalArgumentException(
                    "Invalid minimum similarity"
            );
        }

        this.chunkRepository = chunkRepository;

        this.embeddingService = embeddingService;

        this.projectAccessService = projectAccessService;

        this.defaultTopK = defaultTopK;

        this.minimumSimilarity = minimumSimilarity;
    }

    // Search knowledge documents for an authenticated user
    public SemanticSearchResponse search(

            UUID projectId,

            UUID userId,

            SemanticSearchRequest request) {

        long startTime = System.nanoTime();

        // Verify project ownership
        projectAccessService.getOwnedProject(
                projectId,
                userId
        );

        // Normalize search query
        String query = request.query().strip();

        validateQuery(query);

        // Determine maximum results
        int topK = request.topK() == null
                ? defaultTopK
                : request.topK();

        if (topK < 1 || topK > 10) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "TopK must be between 1 and 10"
            );
        }

        log.info(
                "Semantic search started for project: {}",
                projectId
        );

        // Generate query embedding
        float[] queryEmbedding;

        try {

            queryEmbedding = embeddingService.embedQuery(
                    query
            );

        } catch (IllegalStateException ex) {

            log.error(
                    "Query embedding failed for project: {}",
                    projectId
            );

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Unable to generate search embedding"
            );
        }

        // Retrieve relevant knowledge chunks
        List<SemanticSearchResult> results =
                chunkRepository.searchSimilarChunks(

                        projectId,

                        queryEmbedding,

                        embeddingService.getModel(),

                        topK,

                        minimumSimilarity
                );

        long executionTimeMs =
                (System.nanoTime() - startTime)
                        / 1_000_000;

        log.info(
                "Semantic search completed for project: {}, "
                        + "results: {}, duration: {} ms",
                projectId,
                results.size(),
                executionTimeMs
        );

        return new SemanticSearchResponse(

                projectId,

                query,

                results.size(),

                topK,

                minimumSimilarity,

                executionTimeMs,

                results
        );
    }

    // Validate normalized search query
    private void validateQuery(String query) {

        if (query.length() < 3
                || query.length() > 4000) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Search query must contain 3 to 4000 characters"
            );
        }
    }
}