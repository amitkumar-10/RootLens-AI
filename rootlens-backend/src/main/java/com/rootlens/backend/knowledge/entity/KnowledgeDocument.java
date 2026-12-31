package com.rootlens.backend.knowledge.entity;

import com.rootlens.backend.knowledge.enums.DocumentSourceType;
import com.rootlens.backend.knowledge.enums.DocumentStatus;
import com.rootlens.backend.project.entity.Project;

import jakarta.persistence.*;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "knowledge_documents")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class KnowledgeDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    @Column(nullable = false, length = 255)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false, length = 50)
    private DocumentSourceType sourceType;

    @Column(name = "source_name", length = 500)
    private String sourceName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private DocumentStatus status = DocumentStatus.PENDING;

    @Column(name = "chunk_count", nullable = false)
    private int chunkCount = 0;

    @Getter(AccessLevel.NONE)
    @Column(name = "extracted_content", columnDefinition = "TEXT")
    private String extractedContent;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private Instant updatedAt;

    @Column(name = "processing_claim_id")
    private UUID processingClaimId;

    @Column(name = "processing_started_at")
    private Instant processingStartedAt;

    public KnowledgeDocument(
            Project project,
            String title,
            DocumentSourceType sourceType,
            String sourceName) {

        this.project = project;
        this.title = title;
        this.sourceType = sourceType;
        this.sourceName = sourceName;
    }

    // Start document indexing
    public void startProcessing() {

        if (status != DocumentStatus.PENDING
                && status != DocumentStatus.FAILED) {

            throw new IllegalStateException(
                    "Document cannot be processed"
            );
        }

        if (!hasContent()) {

            throw new IllegalStateException(
                    "Document has no content"
            );
        }

        this.status = DocumentStatus.PROCESSING;
        this.processingClaimId = UUID.randomUUID();
        this.processingStartedAt = Instant.now();
    }

    // Complete document indexing
    public void completeProcessing(int chunkCount) {

        if (status != DocumentStatus.PROCESSING) {

            throw new IllegalStateException(
                    "Document is not processing"
            );
        }

        if (chunkCount <= 0) {

            throw new IllegalArgumentException(
                    "Document must contain at least one chunk"
            );
        }

        this.chunkCount = chunkCount;
        this.status = DocumentStatus.COMPLETED;
        this.processingClaimId = null;
        this.processingStartedAt = null;
    }

    // Mark indexing failure
    public void failProcessing() {

        if (status != DocumentStatus.PROCESSING) {

            throw new IllegalStateException(
                    "Document is not processing"
            );
        }

        this.status = DocumentStatus.FAILED;
        this.processingClaimId = null;
        this.processingStartedAt = null;
    }

    public boolean isCompleted() {
        return status == DocumentStatus.COMPLETED;
    }

    // Store extracted document content
    public void storeContent(String content) {

        if (status != DocumentStatus.PENDING) {
            throw new IllegalStateException(
                    "Document is not pending"
            );
        }

        if (hasContent()) {
            throw new IllegalStateException(
                    "Document already contains content"
            );
        }

        if (content == null || content.isBlank()) {
            throw new IllegalArgumentException(
                    "Document content cannot be empty"
            );
        }

        this.extractedContent = content;
    }

    // Check content availability
    public boolean hasContent() {

        return extractedContent != null
                && !extractedContent.isBlank();
    }

    // Internal access for embedding generation
    public String readContent() {

        return extractedContent;
    }


}