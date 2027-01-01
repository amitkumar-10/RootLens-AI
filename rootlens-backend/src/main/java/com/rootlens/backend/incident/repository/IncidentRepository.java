package com.rootlens.backend.incident.repository;

import com.rootlens.backend.incident.entity.Incident;
import com.rootlens.backend.incident.enums.AlertSource;
import com.rootlens.backend.incident.enums.IncidentSeverity;
import com.rootlens.backend.incident.enums.IncidentStatus;
import com.rootlens.backend.incident.enums.InvestigationStatus;

import com.rootlens.backend.project.enums.ProjectStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface IncidentRepository
        extends JpaRepository<Incident, UUID> {

    // 1. Find incident belonging to a specific project
    Optional<Incident> findByIdAndProject_Id(
            UUID incidentId,
            UUID projectId
    );

    // 2. Detect repeated Grafana alerts
    Optional<Incident> findByProject_IdAndSourceAndFingerprintAndStartedAt(
            UUID projectId,
            AlertSource source,
            String fingerprint,
            Instant startedAt
    );

    // 3. Get all project incidents with pagination
    Page<Incident> findAllByProject_IdOrderByCreatedAtDesc(
            UUID projectId,
            Pageable pageable
    );

    // 4. Filter incidents by status
    Page<Incident> findAllByProject_IdAndStatusOrderByCreatedAtDesc(
            UUID projectId,
            IncidentStatus status,
            Pageable pageable
    );

    // 5. Filter incidents by severity
    Page<Incident> findAllByProject_IdAndSeverityOrderByCreatedAtDesc(
            UUID projectId,
            IncidentSeverity severity,
            Pageable pageable
    );

    // 6. Filter incidents by investigation status
    Page<Incident> findAllByProject_IdAndInvestigationStatusOrderByCreatedAtDesc(
            UUID projectId,
            InvestigationStatus investigationStatus,
            Pageable pageable
    );

    // 7. Filter incidents using multiple optional parameters
    @Query("""
        SELECT i FROM Incident i
        WHERE i.project.id = :projectId
        AND (:status IS NULL OR i.status = :status)
        AND (:severity IS NULL OR i.severity = :severity)
        AND (
            :investigationStatus IS NULL
            OR i.investigationStatus = :investigationStatus
        )
        ORDER BY i.createdAt DESC
        """)
    Page<Incident> filterIncidents(
            @Param("projectId") UUID projectId,
            @Param("status") IncidentStatus status,
            @Param("severity") IncidentSeverity severity,
            @Param("investigationStatus")
            InvestigationStatus investigationStatus,
            Pageable pageable
    );

    // 8. Find incidents awaiting AI investigation
    List<Incident> findByInvestigationStatusOrderByCreatedAtAsc(
            InvestigationStatus investigationStatus,
            Pageable pageable
    );

    // 9. Count incidents by project
    long countByProject_Id(UUID projectId);

    // 10. Count incidents by status
    long countByProject_IdAndStatus(
            UUID projectId,
            IncidentStatus status
    );

    // 11. Count incidents by severity
    long countByProject_IdAndSeverity(
            UUID projectId,
            IncidentSeverity severity
    );

    // Claim the oldest pending incident
    // Claim pending incidents and eligible automatic retries
    @Query(value = """
        SELECT i.*
        FROM incidents i

        JOIN projects p
            ON p.id = i.project_id

        JOIN users u
            ON u.id = p.owner_id

        WHERE (
            i.investigation_status = 'PENDING'

            OR (

                i.investigation_status = 'FAILED'

                AND i.next_retry_at IS NOT NULL

                AND i.next_retry_at <= CURRENT_TIMESTAMP
            )
        )

        AND i.status IN ('OPEN', 'ACKNOWLEDGED')

        AND i.recovered_at IS NULL

        AND p.status = 'ACTIVE'

        AND u.enabled = true

        ORDER BY
            COALESCE(i.next_retry_at, i.created_at) ASC,
            i.id ASC

        LIMIT 1

        FOR UPDATE OF i SKIP LOCKED
        """, nativeQuery = true)
    Optional<Incident> findNextPendingIncident();


    // Lock incident before updating investigation result
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT i FROM Incident i
        WHERE i.id = :incidentId
        """)
    Optional<Incident> findByIdForUpdate(
            @Param("incidentId") UUID incidentId
    );


    // Find abandoned investigations with database locking
    @Query(value = """
        SELECT i.*
        FROM incidents i

        WHERE i.investigation_status = 'IN_PROGRESS'

        AND (
            i.investigation_started_at < :cutoff
            OR i.investigation_started_at IS NULL
        )

        ORDER BY i.investigation_started_at ASC NULLS FIRST

        LIMIT 50

        FOR UPDATE OF i SKIP LOCKED
        """, nativeQuery = true)
    List<Incident> findTimedOutInvestigations(

            @Param("cutoff") Instant cutoff
    );

    // Validate investigation ownership and active claim
    @Query("""
        SELECT i.project.id
        FROM Incident i
        WHERE i.id = :incidentId
        AND i.project.id = :projectId
        AND i.investigationClaimId = :claimId
        AND i.investigationStatus = :status
        AND i.project.status = :projectStatus
        AND i.project.owner.enabled = true
        """)
    Optional<UUID> findAuthorizedInvestigationProject(
            @Param("incidentId") UUID incidentId,
            @Param("projectId") UUID projectId,
            @Param("claimId") UUID claimId,
            @Param("status") InvestigationStatus status,
            @Param("projectStatus") ProjectStatus projectStatus
    );


}