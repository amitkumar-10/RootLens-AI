package com.rootlens.backend.investigation.queue;

import com.rootlens.backend.agent.dto.AiInvestigationReport;

import com.rootlens.backend.incident.entity.Incident;
import com.rootlens.backend.incident.enums.IncidentStatus;
import com.rootlens.backend.incident.enums.InvestigationStatus;
import com.rootlens.backend.incident.repository.IncidentRepository;

import com.rootlens.backend.investigation.service.InvestigationRetryPolicy;

import com.rootlens.backend.project.enums.ProjectStatus;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.TimeoutException;

@Slf4j
@Service
@RequiredArgsConstructor
public class InvestigationQueueService {

    private final IncidentRepository incidentRepository;

    private final JsonMapper jsonMapper;

    private final InvestigationRetryPolicy retryPolicy;

    @Value("${app.investigation.queue.timeout-seconds:600}")
    private long timeoutSeconds;

    // ==========================================
    // 1. Claim pending or retryable investigation
    // ==========================================

    @Transactional
    public Optional<InvestigationJob> claimNextIncident() {

        Optional<Incident> optionalIncident =
                incidentRepository.findNextPendingIncident();

        if (optionalIncident.isEmpty()) {
            return Optional.empty();
        }

        Incident incident = optionalIncident.get();

        // Generate unique investigation claim
        incident.startInvestigation();

        incidentRepository.saveAndFlush(incident);

        log.info(
                "Investigation claimed for incident: {}, Retry count: {}",
                incident.getId(),
                incident.getInvestigationRetryCount()
        );

        return Optional.of(
                new InvestigationJob(
                        incident.getId(),
                        incident.getProject().getId(),
                        incident.getInvestigationClaimId()
                )
        );
    }

    // ==========================================
    // 2. Save AI report and complete investigation
    // ==========================================

    @Transactional
    public boolean markCompleted(
            InvestigationJob job,
            AiInvestigationReport report) {

        Objects.requireNonNull(
                report,
                "Investigation report cannot be null"
        );

        Optional<Incident> optionalIncident =
                findClaimedIncident(job);

        // Reject expired or invalid worker claim
        if (optionalIncident.isEmpty()) {

            log.warn(
                    "Completion rejected. Inactive claim for incident: {}",
                    job.incidentId()
            );

            return false;
        }

        Incident incident = optionalIncident.get();

        // Reject timed-out investigation results
        if (incident.getInvestigationStartedAt() == null

                || !incident.getInvestigationStartedAt()
                .plusSeconds(timeoutSeconds)
                .isAfter(Instant.now())) {

            recoverIncident(incident);

            incidentRepository.saveAndFlush(incident);

            log.warn(
                    "Late investigation result rejected: {}",
                    incident.getId()
            );

            return false;
        }

        // Convert AI report into JSON
        String reportJson =
                jsonMapper.writeValueAsString(report);

        // Store generated report
        incident.saveInvestigationReport(reportJson);

        // Complete investigation
        incident.completeInvestigation();

        // Save report and status atomically
        incidentRepository.saveAndFlush(incident);

        log.info(
                "Investigation completed and report saved: {}",
                incident.getId()
        );

        return true;
    }

    // ==========================================
    // 3. Handle manual investigation failure
    // ==========================================

    @Transactional
    public void markFailed(InvestigationJob job) {

        findClaimedIncident(job).ifPresent(incident -> {

            incident.failInvestigation(
                    "Investigation execution failed"
            );

            incidentRepository.saveAndFlush(incident);

            log.warn(
                    "Manual investigation failed: {}",
                    incident.getId()
            );
        });
    }

    // ==========================================
    // 4. Handle automatic investigation failure
    // ==========================================

    @Transactional
    public void handleAutomaticFailure(
            InvestigationJob job,
            Throwable exception) {

        Optional<Incident> optionalIncident =
                findClaimedIncident(job);

        if (optionalIncident.isEmpty()) {

            log.warn(
                    "Failure update rejected. Inactive claim: {}",
                    job.incidentId()
            );

            return;
        }

        Incident incident = optionalIncident.get();

        // Prevent retries for ineligible incidents
        if (!isEligibleForRecovery(incident)) {

            incident.skipInvestigation();

            incidentRepository.saveAndFlush(incident);

            log.info(
                    "Investigation skipped for incident: {}",
                    incident.getId()
            );

            return;
        }

        int retryCount =
                incident.getInvestigationRetryCount();

        // Check whether failure is temporary
        if (retryPolicy.shouldRetry(
                exception,
                retryCount)) {

            long delaySeconds =
                    retryPolicy.calculateDelaySeconds(
                            retryCount
                    );

            incident.scheduleRetry(
                    "Temporary investigation failure",
                    delaySeconds
            );

            log.warn(
                    "Retry scheduled. Incident: {}, "
                            + "Retry number: {}, Delay: {} seconds",
                    incident.getId(),
                    incident.getInvestigationRetryCount(),
                    delaySeconds
            );

        } else {

            incident.failInvestigation(
                    "Investigation failed. "
                            + "Automatic retries unavailable or exhausted"
            );

            log.error(
                    "Investigation permanently failed. "
                            + "Incident: {}, Retry count: {}",
                    incident.getId(),
                    retryCount
            );
        }

        incidentRepository.saveAndFlush(incident);
    }

    // ==========================================
    // 5. Recover abandoned investigations
    // ==========================================

    @Transactional
    public void recoverTimedOutInvestigations() {

        Instant cutoff = Instant.now()
                .minusSeconds(timeoutSeconds);

        List<Incident> timedOutIncidents =
                incidentRepository.findTimedOutInvestigations(
                        cutoff
                );

        if (timedOutIncidents.isEmpty()) {
            return;
        }

        log.warn(
                "Found {} timed-out investigations",
                timedOutIncidents.size()
        );

        // Process each abandoned investigation
        for (Incident incident : timedOutIncidents) {

            recoverIncident(incident);
        }

        // Persist recovery changes
        incidentRepository.saveAllAndFlush(
                timedOutIncidents
        );
    }

    // ==========================================
    // 6. Recover individual timed-out investigation
    // ==========================================

    private void recoverIncident(Incident incident) {

        // Skip recovered or inactive incidents
        if (!isEligibleForRecovery(incident)) {

            incident.skipInvestigation();

            log.info(
                    "Recovery skipped for incident: {}",
                    incident.getId()
            );

            return;
        }

        int retryCount =
                incident.getInvestigationRetryCount();

        TimeoutException timeoutException =
                new TimeoutException(
                        "Investigation execution timed out"
                );

        // Check retry eligibility
        if (retryPolicy.shouldRetry(
                timeoutException,
                retryCount)) {

            long delaySeconds =
                    retryPolicy.calculateDelaySeconds(
                            retryCount
                    );

            incident.scheduleRetry(
                    "Investigation timed out",
                    delaySeconds
            );

            log.warn(
                    "Timed-out investigation scheduled for retry. "
                            + "Incident: {}, Retry: {}, Delay: {} seconds",
                    incident.getId(),
                    incident.getInvestigationRetryCount(),
                    delaySeconds
            );

        } else {

            incident.failInvestigation(
                    "Investigation timed out. Maximum retries exhausted"
            );

            log.error(
                    "Timed-out investigation permanently failed: {}",
                    incident.getId()
            );
        }
    }

    // ==========================================
    // 7. Check incident recovery eligibility
    // ==========================================

    private boolean isEligibleForRecovery(
            Incident incident) {

        boolean validIncidentStatus =

                incident.getStatus() == IncidentStatus.OPEN

                        || incident.getStatus()
                        == IncidentStatus.ACKNOWLEDGED;

        boolean activeProject =

                incident.getProject().getStatus()
                        == ProjectStatus.ACTIVE;

        boolean activeUser =

                incident.getProject()
                        .getOwner()
                        .isEnabled();

        return validIncidentStatus

                && incident.getRecoveredAt() == null

                && activeProject

                && activeUser;
    }

    // ==========================================
    // 8. Verify investigation worker ownership
    // ==========================================

    private Optional<Incident> findClaimedIncident(
            InvestigationJob job) {

        return incidentRepository
                .findByIdForUpdate(job.incidentId())

                // Verify project ownership
                .filter(incident ->
                        incident.getProject()
                                .getId()
                                .equals(job.projectId())
                )

                // Verify investigation status
                .filter(incident ->
                        incident.getInvestigationStatus()
                                == InvestigationStatus.IN_PROGRESS
                )

                // Verify current worker claim
                .filter(incident ->
                        job.claimId() != null
                                && job.claimId().equals(
                                incident.getInvestigationClaimId()
                        )
                );
    }
}