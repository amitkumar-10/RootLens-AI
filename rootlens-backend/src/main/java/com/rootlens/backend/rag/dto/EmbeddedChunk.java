package com.rootlens.backend.rag.dto;

public record EmbeddedChunk(

        int chunkIndex,

        String content,

        float[] embedding,

        String embeddingModel

) {}