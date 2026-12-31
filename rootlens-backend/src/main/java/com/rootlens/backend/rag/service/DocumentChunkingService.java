package com.rootlens.backend.rag.service;

import com.rootlens.backend.rag.dto.DocumentChunk;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class DocumentChunkingService {

    private final int chunkSize;
    private final int chunkOverlap;
    private final int maxChunks;

    public DocumentChunkingService(

            @Value("${app.rag.chunk-size:1000}")
            int chunkSize,

            @Value("${app.rag.chunk-overlap:150}")
            int chunkOverlap,

            @Value("${app.rag.max-chunks:250}")
            int maxChunks) {

        if (chunkSize < 100
                || chunkOverlap < 0
                || chunkOverlap >= chunkSize / 2
                || maxChunks <= 0) {

            throw new IllegalArgumentException(
                    "Invalid document chunking configuration"
            );
        }

        this.chunkSize = chunkSize;
        this.chunkOverlap = chunkOverlap;
        this.maxChunks = maxChunks;
    }

    // Split document into overlapping chunks
    public List<DocumentChunk> split(String content) {

        if (content == null || content.isBlank()) {

            throw new IllegalArgumentException(
                    "Document content cannot be empty"
            );
        }

        String text = content.strip();

        List<DocumentChunk> chunks = new ArrayList<>();

        int start = 0;
        int index = 0;

        while (start < text.length()) {

            int end = Math.min(
                    start + chunkSize,
                    text.length()
            );

            // Find a suitable text boundary
            if (end < text.length()) {

                end = findBoundary(text, start, end);
            }

            // Avoid splitting a Unicode character
            if (end < text.length()
                    && Character.isHighSurrogate(
                    text.charAt(end - 1))) {

                end--;
            }

            String chunk = text.substring(start, end)
                    .strip();

            if (!chunk.isBlank()) {

                if (chunks.size() >= maxChunks) {

                    throw new IllegalArgumentException(
                            "Document exceeds maximum chunk limit"
                    );
                }

                chunks.add(
                        new DocumentChunk(index++, chunk)
                );
            }

            // Last chunk reached
            if (end >= text.length()) {
                break;
            }

            // Preserve overlap between chunks
            int nextStart = end - chunkOverlap;

            if (Character.isLowSurrogate(
                    text.charAt(nextStart))) {

                nextStart++;
            }

            start = Math.max(start + 1, nextStart);
        }

        if (chunks.isEmpty()) {

            throw new IllegalArgumentException(
                    "No usable chunks generated"
            );
        }

        return List.copyOf(chunks);
    }

    // Prefer paragraph and sentence boundaries
    private int findBoundary(
            String text,
            int start,
            int end) {

        int minimumBoundary =
                start + (chunkSize * 80 / 100);

        // Paragraph boundary
        int paragraph = text.lastIndexOf(
                "\n\n",
                end - 2
        );

        if (paragraph >= minimumBoundary) {
            return paragraph + 2;
        }

        // Sentence boundary
        int sentence = text.lastIndexOf(
                ". ",
                end - 2
        );

        if (sentence >= minimumBoundary) {
            return sentence + 1;
        }

        // Line boundary
        int line = text.lastIndexOf(
                '\n',
                end - 1
        );

        if (line >= minimumBoundary) {
            return line + 1;
        }

        // Word boundary
        int space = text.lastIndexOf(
                ' ',
                end - 1
        );

        if (space >= minimumBoundary) {
            return space;
        }

        return end;
    }
}