package com.rootlens.backend.investigation.scheduler;

import com.rootlens.backend.investigation.engine.InvestigationEngine;
import com.rootlens.backend.investigation.queue.InvestigationQueueService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.boot.autoconfigure.condition
        .ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
        name = "app.investigation.queue.enabled",
        havingValue = "true"
)
public class InvestigationScheduler {

    private final InvestigationQueueService queueService;

    private final InvestigationEngine investigationEngine;

    // Automatically process pending incidents
    @Scheduled(
            fixedDelayString =
                    "${app.investigation.queue.poll-interval:5000}"
    )
    public void processPendingInvestigations() {

        queueService.claimNextIncident()
                .ifPresent(job -> {

                    try {

                        log.info(
                                "Starting AI investigation: {}",
                                job.incidentId()
                        );

                        investigationEngine.investigate(job);

                        queueService.markCompleted(job);

                    } catch (Exception ex) {

                        log.error(
                                "Investigation failed for incident: {}, type: {}",
                                job.incidentId(),
                                ex.getClass().getSimpleName()
                        );

                        queueService.markFailed(job);
                    }
                });
    }

    // Check for abandoned investigations every minute
    @Scheduled(fixedDelay = 60000)
    public void recoverTimedOutInvestigations() {

        queueService.recoverTimedOutInvestigations();
    }
}