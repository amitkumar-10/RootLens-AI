package com.rootlens.backend.rag.dto;

import java.util.List;
import java.util.UUID;

public record SemanticSearchResponse(

        UUID projectId,

        String query,

        int totalResults,

        int topK,

        double minimumSimilarity,

        long executionTimeMs,

        List<SemanticSearchResult> results

) {}