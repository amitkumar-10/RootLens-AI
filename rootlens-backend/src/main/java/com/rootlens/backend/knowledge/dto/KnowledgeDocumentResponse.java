package com.rootlens.backend.knowledge.dto;

import com.rootlens.backend.knowledge.enums.DocumentSourceType;
import com.rootlens.backend.knowledge.enums.DocumentStatus;

import java.time.Instant;
import java.util.UUID;

public record KnowledgeDocumentResponse(

        UUID id,

        UUID projectId,

        String title,

        DocumentSourceType sourceType,

        String sourceName,

        DocumentStatus status,

        int chunkCount,

        Instant createdAt,

        Instant updatedAt

) {}