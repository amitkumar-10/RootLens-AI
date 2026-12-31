package com.rootlens.backend.knowledge.dto;

import com.rootlens.backend.knowledge.enums.DocumentStatus;

import java.util.UUID;

public record DocumentContentResponse(

        UUID documentId,

        UUID projectId,

        String title,

        DocumentStatus status,

        int characterCount,

        boolean contentAvailable

) {}