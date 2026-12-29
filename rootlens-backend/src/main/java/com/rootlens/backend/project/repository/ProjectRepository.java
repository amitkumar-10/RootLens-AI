package com.rootlens.backend.project.repository;

import com.rootlens.backend.project.entity.Project;
import com.rootlens.backend.project.enums.ProjectEnvironment;
import com.rootlens.backend.project.enums.ProjectStatus;

import org.springframework.data.jpa.repository.JpaRepository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProjectRepository
        extends JpaRepository<Project, UUID> {

    // Find all projects belonging to a user
    List<Project> findAllByOwner_IdOrderByCreatedAtDesc(
            UUID ownerId
    );

    // Find a specific project belonging to a user
    Optional<Project> findByIdAndOwner_Id(
            UUID projectId,
            UUID ownerId
    );

    // Filter projects by status
    List<Project> findAllByOwner_IdAndStatusOrderByCreatedAtDesc(
            UUID ownerId,
            ProjectStatus status
    );

    // Check duplicate project during creation
    boolean existsByOwner_IdAndNameAndEnvironment(
            UUID ownerId,
            String name,
            ProjectEnvironment environment
    );

    // Check duplicate project during update
    boolean existsByOwner_IdAndNameAndEnvironmentAndIdNot(
            UUID ownerId,
            String name,
            ProjectEnvironment environment,
            UUID projectId
    );

    // Count projects belonging to a user
    long countByOwner_Id(UUID ownerId);

    Optional<Project> findByIdAndStatusAndOwner_EnabledTrue(
            UUID projectId,
            ProjectStatus status
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
    SELECT p FROM Project p
    WHERE p.id = :projectId
    """)
    Optional<Project> findForWebhookProcessing(
            @Param("projectId") UUID projectId
    );
}