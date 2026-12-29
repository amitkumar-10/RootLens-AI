package com.rootlens.backend.integration.repository;

import com.rootlens.backend.integration.entity.Integration;
import com.rootlens.backend.integration.enums.IntegrationStatus;
import com.rootlens.backend.integration.enums.IntegrationType;

import org.springframework.data.jpa.repository.JpaRepository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface IntegrationRepository
        extends JpaRepository<Integration, UUID> {

    // Get all integrations of a project
    List<Integration> findAllByProject_Id(UUID projectId);

    // Get integration by project and provider
    Optional<Integration> findByProject_IdAndType(
            UUID projectId,
            IntegrationType type
    );

    // Get specific integration within a project
    Optional<Integration> findByIdAndProject_Id(
            UUID integrationId,
            UUID projectId
    );

    // Check whether integration already exists
    boolean existsByProject_IdAndType(
            UUID projectId,
            IntegrationType type
    );

    // Get integrations by connection status
    List<Integration> findAllByProject_IdAndStatus(
            UUID projectId,
            IntegrationStatus status
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
    SELECT i FROM Integration i
    WHERE i.id = :integrationId
    AND i.project.id = :projectId
    """)
    Optional<Integration> findForUpdate(
            @Param("integrationId") UUID integrationId,
            @Param("projectId") UUID projectId
    );
}