package com.rootlens.backend.investigation.worker;

import com.rootlens.backend.agent.dto.AiInvestigationReport;
import com.rootlens.backend.agent.service.InvestigationAgentService;
import com.rootlens.backend.investigation.queue.InvestigationJob;
import com.rootlens.backend.investigation.queue.InvestigationQueueService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Service;

import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class InvestigationWorker {

    private final InvestigationQueueService queueService;

    private final InvestigationAgentService agentService;

    // Claim pending or retryable incident
    public void processNextIncident() {

        Optional<InvestigationJob> optionalJob =
                queueService.claimNextIncident();

        if (optionalJob.isEmpty()) {
            return;
        }

        executeInvestigation(optionalJob.get());
    }

    // Execute investigation
    private void executeInvestigation(
            InvestigationJob job) {

        long startTime = System.nanoTime();

        try {

            log.info(
                    "Automatic investigation started. "
                            + "Incident: {}, Thread: {}",
                    job.incidentId(),
                    Thread.currentThread().getName()
            );

            // Execute AI investigation
            AiInvestigationReport report =
                    agentService.investigate(job);

            if (report == null) {

                throw new IllegalStateException(
                        "Empty investigation report"
                );
            }

            // Save generated report
            boolean completed =
                    queueService.markCompleted(
                            job,
                            report
                    );

            if (!completed) {

                log.warn(
                        "Investigation claim expired: {}",
                        job.incidentId()
                );

                return;
            }

            long duration =
                    (System.nanoTime() - startTime)
                            / 1_000_000;

            log.info(
                    "Automatic investigation completed. "
                            + "Incident: {}, Duration: {} ms",
                    job.incidentId(),
                    duration
            );

        } catch (RuntimeException ex) {

            log.error(
                    "Automatic investigation failed. "
                            + "Incident: {}, Error: {}",
                    job.incidentId(),
                    ex.getClass().getSimpleName()
            );

            handleFailure(job, ex);
        }
    }

    // Schedule retry or permanently fail
    private void handleFailure(
            InvestigationJob job,
            RuntimeException exception) {

        try {

            queueService.handleAutomaticFailure(
                    job,
                    exception
            );

        } catch (RuntimeException ex) {

            log.error(
                    "Unable to persist investigation failure. "
                            + "Incident: {}, Error: {}",
                    job.incidentId(),
                    ex.getClass().getSimpleName()
            );
        }
    }
}