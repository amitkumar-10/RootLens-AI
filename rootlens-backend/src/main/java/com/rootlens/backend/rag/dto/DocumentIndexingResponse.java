package com.rootlens.backend.rag.dto;

import com.rootlens.backend.knowledge.enums.DocumentStatus;

import java.util.UUID;

public record DocumentIndexingResponse(

        UUID documentId,

        UUID projectId,

        String title,

        DocumentStatus status,

        int chunkCount,

        String embeddingModel,

        int dimensions,

        long executionTimeMs

) {}