package com.rootlens.backend.rag.dto;

public record DocumentChunk(

        int chunkIndex,

        String content

) {}