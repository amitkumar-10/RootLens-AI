package com.rootlens.backend.investigation.queue;

import com.rootlens.backend.incident.entity.Incident;
import com.rootlens.backend.incident.enums.InvestigationStatus;
import com.rootlens.backend.incident.repository.IncidentRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class InvestigationQueueService {

    private final IncidentRepository incidentRepository;

    @Value("${app.investigation.queue.timeout-seconds:600}")
    private long timeoutSeconds;

    // Claim pending investigation
    @Transactional
    public Optional<InvestigationJob> claimNextIncident() {

        Optional<Incident> optionalIncident =
                incidentRepository.findNextPendingIncident();

        if (optionalIncident.isEmpty()) {
            return Optional.empty();
        }

        Incident incident = optionalIncident.get();

        incident.startInvestigation();

        incidentRepository.saveAndFlush(incident);

        log.info(
                "Investigation claimed for incident: {}",
                incident.getId()
        );

        return Optional.of(
                new InvestigationJob(
                        incident.getId(),
                        incident.getProject().getId(),
                        incident.getInvestigationClaimId()
                )
        );
    }

    // Mark investigation as completed
    @Transactional
    public void markCompleted(InvestigationJob job) {

        findClaimedIncident(job).ifPresent(incident -> {

            incident.completeInvestigation();

            incidentRepository.save(incident);

            log.info(
                    "Investigation completed: {}",
                    incident.getId()
            );
        });
    }

    // Mark investigation as failed
    @Transactional
    public void markFailed(InvestigationJob job) {

        findClaimedIncident(job).ifPresent(incident -> {

            incident.failInvestigation(
                    "Investigation execution failed"
            );

            incidentRepository.save(incident);

            log.warn(
                    "Investigation failed: {}",
                    incident.getId()
            );
        });
    }

    // Detect abandoned investigations
    @Transactional
    public void recoverTimedOutInvestigations() {

        Instant cutoff = Instant.now()
                .minusSeconds(timeoutSeconds);

        int count = incidentRepository
                .markTimedOutInvestigations(cutoff);

        if (count > 0) {

            log.warn(
                    "Marked {} timed-out investigations as failed",
                    count
            );
        }
    }

    // Verify current worker owns the investigation
    private Optional<Incident> findClaimedIncident(
            InvestigationJob job) {

        return incidentRepository
                .findByIdForUpdate(job.incidentId())
                .filter(incident ->
                        incident.getInvestigationStatus()
                                == InvestigationStatus.IN_PROGRESS
                )
                .filter(incident ->
                        job.claimId().equals(
                                incident.getInvestigationClaimId()
                        )
                );
    }
}