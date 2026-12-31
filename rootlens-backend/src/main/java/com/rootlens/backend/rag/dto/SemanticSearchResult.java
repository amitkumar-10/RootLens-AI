package com.rootlens.backend.rag.dto;

import com.rootlens.backend.knowledge.enums.DocumentSourceType;

import java.util.UUID;

public record SemanticSearchResult(

        UUID chunkId,

        UUID documentId,

        String documentTitle,

        DocumentSourceType sourceType,

        String sourceName,

        int chunkIndex,

        String content,

        double similarityScore

) {}