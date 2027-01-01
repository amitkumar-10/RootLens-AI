package com.rootlens.backend.agent.service;

import com.rootlens.backend.agent.dto.AiInvestigationReport;
import com.rootlens.backend.agent.dto.InvestigationExecutionResponse;

import com.rootlens.backend.incident.entity.Incident;
import com.rootlens.backend.incident.enums.IncidentStatus;
import com.rootlens.backend.incident.enums.InvestigationStatus;
import com.rootlens.backend.incident.repository.IncidentRepository;

import com.rootlens.backend.investigation.queue.InvestigationJob;
import com.rootlens.backend.investigation.queue.InvestigationQueueService;

import com.rootlens.backend.project.service.ProjectAccessService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.util.Objects;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class ManualInvestigationService {

    private final IncidentRepository incidentRepository;

    private final ProjectAccessService projectAccessService;

    private final InvestigationAgentService agentService;

    private final InvestigationQueueService queueService;

    private final TransactionTemplate transactionTemplate;

    // ==========================================
    // 1. Execute manual investigation
    // ==========================================

    public InvestigationExecutionResponse investigate(

            UUID projectId,

            UUID incidentId,

            UUID userId) {

        InvestigationJob job = claimIncident(
                projectId,
                incidentId,
                userId
        );

        try {

            log.info(
                    "Manual investigation started for incident: {}",
                    incidentId
            );

            // Execute AI agent outside database transaction
            AiInvestigationReport report =
                    agentService.investigate(job);

            if (report == null) {

                throw new IllegalStateException(
                        "Investigation returned an empty report"
                );
            }

            // Shared report storage and claim validation
            boolean completed = queueService.markCompleted(
                    job,
                    report
            );

            if (!completed) {

                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Investigation claim expired or timed out"
                );
            }

            // Retrieve persisted investigation details
            return buildResponse(
                    projectId,
                    incidentId,
                    report
            );

        } catch (RuntimeException ex) {

            log.error(
                    "Manual investigation failed. "
                            + "Incident: {}, Error: {}",
                    incidentId,
                    ex.getClass().getSimpleName()
            );

            handleFailure(job);

            if (ex instanceof ResponseStatusException statusException) {

                throw statusException;
            }

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "AI investigation failed. Please retry."
            );
        }
    }

    // ==========================================
    // 2. Claim incident with database locking
    // ==========================================

    private InvestigationJob claimIncident(

            UUID projectId,

            UUID incidentId,

            UUID userId) {

        return Objects.requireNonNull(

                transactionTemplate.execute(transaction -> {

                    // Verify ownership and project status
                    projectAccessService.getActiveProject(
                            projectId,
                            userId
                    );

                    // Acquire database row lock
                    Incident incident = getLockedIncident(
                            projectId,
                            incidentId
                    );

                    validateIncident(incident);

                    // Generate unique investigation claim
                    incident.startInvestigation();

                    incidentRepository.saveAndFlush(incident);

                    return new InvestigationJob(
                            incident.getId(),
                            projectId,
                            incident.getInvestigationClaimId()
                    );
                })
        );
    }

    // ==========================================
    // 3. Validate incident eligibility
    // ==========================================

    private void validateIncident(Incident incident) {

        // Only open or acknowledged incidents
        if (incident.getStatus() != IncidentStatus.OPEN

                && incident.getStatus()
                != IncidentStatus.ACKNOWLEDGED) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Only open or acknowledged incidents can be investigated"
            );
        }

        // Prevent investigation after recovery
        if (incident.getRecoveredAt() != null) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Incident has already recovered"
            );
        }

        // Prevent concurrent investigation
        if (incident.getInvestigationStatus()
                == InvestigationStatus.IN_PROGRESS) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Investigation is already running"
            );
        }

        // Prevent duplicate completed investigations
        if (incident.getInvestigationStatus()
                == InvestigationStatus.COMPLETED) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Investigation has already completed"
            );
        }

        // Prevent bypassing scheduled retry
        if (incident.getNextRetryAt() != null) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Automatic retry is already scheduled"
            );
        }

        // Only pending investigations can be claimed
        if (incident.getInvestigationStatus()
                != InvestigationStatus.PENDING) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Incident is not pending investigation"
            );
        }
    }

    // ==========================================
    // 4. Build investigation response
    // ==========================================

    private InvestigationExecutionResponse buildResponse(

            UUID projectId,

            UUID incidentId,

            AiInvestigationReport report) {

        Incident incident = incidentRepository
                .findByIdAndProject_Id(
                        incidentId,
                        projectId
                )
                .orElseThrow(this::incidentNotFound);

        if (incident.getInvestigationStatus()
                != InvestigationStatus.COMPLETED

                || !incident.hasInvestigationReport()) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Investigation report is unavailable"
            );
        }

        long executionTimeMs = Duration.between(

                incident.getInvestigationStartedAt(),

                incident.getInvestigationCompletedAt()

        ).toMillis();

        log.info(
                "Manual investigation completed. "
                        + "Incident: {}, Duration: {} ms",
                incidentId,
                executionTimeMs
        );

        return new InvestigationExecutionResponse(

                incident.getId(),

                projectId,

                incident.getInvestigationStatus(),

                incident.getInvestigationStartedAt(),

                incident.getInvestigationCompletedAt(),

                executionTimeMs,

                report
        );
    }

    // ==========================================
    // 5. Handle investigation failure
    // ==========================================

    private void handleFailure(InvestigationJob job) {

        try {

            queueService.markFailed(job);

        } catch (RuntimeException ex) {

            log.error(
                    "Unable to record manual investigation failure: {}",
                    job.incidentId()
            );
        }
    }

    // ==========================================
    // 6. Retrieve incident with pessimistic lock
    // ==========================================

    private Incident getLockedIncident(

            UUID projectId,

            UUID incidentId) {

        return incidentRepository
                .findByIdForUpdate(incidentId)

                .filter(incident ->
                        incident.getProject()
                                .getId()
                                .equals(projectId)
                )

                .orElseThrow(this::incidentNotFound);
    }

    // ==========================================
    // 7. Incident not found exception
    // ==========================================

    private ResponseStatusException incidentNotFound() {

        return new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Incident not found"
        );
    }
}