package com.rootlens.backend.knowledge.repository;

import com.rootlens.backend.knowledge.entity.KnowledgeDocument;
import com.rootlens.backend.knowledge.enums.DocumentStatus;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rootlens.backend.knowledge.enums.DocumentSourceType;

import java.util.Optional;
import java.util.UUID;

public interface KnowledgeDocumentRepository
        extends JpaRepository<KnowledgeDocument, UUID> {

    // Find document within a project
    Optional<KnowledgeDocument> findByIdAndProject_Id(
            UUID documentId,
            UUID projectId
    );

    // Retrieve project documents
    Page<KnowledgeDocument> findAllByProject_IdOrderByCreatedAtDesc(
            UUID projectId,
            Pageable pageable
    );

    // Filter documents by processing status
    Page<KnowledgeDocument>
    findAllByProject_IdAndStatusOrderByCreatedAtDesc(
            UUID projectId,
            DocumentStatus status,
            Pageable pageable
    );

    // Count project documents
    long countByProject_Id(UUID projectId);

    // Lock document during processing or deletion
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT d FROM KnowledgeDocument d
        WHERE d.id = :documentId
        AND d.project.id = :projectId
        """)
    Optional<KnowledgeDocument> findForUpdate(
            @Param("documentId") UUID documentId,
            @Param("projectId") UUID projectId
    );

    // Find previously saved incident resolution
    Optional<KnowledgeDocument>
    findByProject_IdAndSourceTypeAndSourceName(

            UUID projectId,

            DocumentSourceType sourceType,

            String sourceName
    );

}