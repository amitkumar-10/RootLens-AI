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

import tools.jackson.databind.json.JsonMapper;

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

    private final JsonMapper jsonMapper;

    // 1. Execute manual investigation
    public InvestigationExecutionResponse investigate(

            UUID projectId,
            UUID incidentId,
            UUID userId) {

        // Claim incident in a short transaction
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

            // Execute Gemini outside database transaction
            AiInvestigationReport report =
                    agentService.investigate(job);

            // Convert structured report into JSON
            String reportJson =
                    jsonMapper.writeValueAsString(report);

            // Save generated report
            return completeInvestigation(
                    job,
                    report,
                    reportJson
            );

        } catch (RuntimeException ex) {

            log.error(
                    "Investigation failed for incident: {}, error: {}",
                    incidentId,
                    ex.getClass().getSimpleName()
            );

            // Mark the current investigation as failed
            try {

                queueService.markFailed(job);

            } catch (RuntimeException failure) {

                log.error(
                        "Unable to update failed investigation: {}",
                        incidentId
                );
            }

            if (ex instanceof ResponseStatusException statusException) {

                throw statusException;
            }

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "AI investigation failed. Please retry."
            );
        }
    }

    // 2. Claim a specific incident
    private InvestigationJob claimIncident(

            UUID projectId,
            UUID incidentId,
            UUID userId) {

        return Objects.requireNonNull(
                transactionTemplate.execute(transaction -> {

                    // Check project ownership and active status
                    projectAccessService.getActiveProject(
                            projectId,
                            userId
                    );

                    Incident incident = getLockedIncident(
                            projectId,
                            incidentId
                    );

                    // Prevent investigation of closed incidents
                    if (incident.getStatus() != IncidentStatus.OPEN &&
                            incident.getStatus()
                                    != IncidentStatus.ACKNOWLEDGED) {

                        throw new ResponseStatusException(
                                HttpStatus.CONFLICT,
                                "Only open or acknowledged incidents can be investigated"
                        );
                    }

                    // Prevent investigation of recovered incidents
                    if (incident.getRecoveredAt() != null) {

                        throw new ResponseStatusException(
                                HttpStatus.CONFLICT,
                                "Incident has already recovered"
                        );
                    }

                    // Prevent duplicate investigations
                    if (incident.getInvestigationStatus()
                            != InvestigationStatus.PENDING) {

                        throw new ResponseStatusException(
                                HttpStatus.CONFLICT,
                                "Incident is not pending investigation"
                        );
                    }

                    // Generate investigation claim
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

    // 3. Save report and complete investigation
    private InvestigationExecutionResponse completeInvestigation(

            InvestigationJob job,
            AiInvestigationReport report,
            String reportJson) {

        return Objects.requireNonNull(
                transactionTemplate.execute(transaction -> {

                    Incident incident = getLockedIncident(
                            job.projectId(),
                            job.incidentId()
                    );

                    // Verify the current worker still owns the claim
                    if (incident.getInvestigationStatus()
                            != InvestigationStatus.IN_PROGRESS ||

                            !job.claimId().equals(
                                    incident.getInvestigationClaimId()
                            )) {

                        throw new ResponseStatusException(
                                HttpStatus.CONFLICT,
                                "Investigation claim is no longer active"
                        );
                    }

                    // Persist report and complete investigation
                    incident.saveInvestigationReport(reportJson);

                    incident.completeInvestigation();

                    incidentRepository.saveAndFlush(incident);

                    long executionTimeMs = Duration.between(
                            incident.getInvestigationStartedAt(),
                            incident.getInvestigationCompletedAt()
                    ).toMillis();

                    log.info(
                            "Investigation completed for incident: {}, duration: {} ms",
                            incident.getId(),
                            executionTimeMs
                    );

                    return new InvestigationExecutionResponse(
                            incident.getId(),
                            job.projectId(),
                            incident.getInvestigationStatus(),
                            incident.getInvestigationStartedAt(),
                            incident.getInvestigationCompletedAt(),
                            executionTimeMs,
                            report
                    );
                })
        );
    }

    // 4. Retrieve incident with database lock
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
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Incident not found"
                        )
                );
    }
}