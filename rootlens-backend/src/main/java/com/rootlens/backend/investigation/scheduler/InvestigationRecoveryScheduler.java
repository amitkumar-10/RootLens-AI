package com.rootlens.backend.investigation.scheduler;

import com.rootlens.backend.investigation.queue.InvestigationQueueService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
        prefix = "app.investigation.automation",
        name = "enabled",
        havingValue = "true"
)
public class InvestigationRecoveryScheduler {

    private final InvestigationQueueService queueService;

    // Periodically recover abandoned investigations
    @Scheduled(
            fixedDelayString =
                    "${app.investigation.automation.recovery-interval-ms:60000}",

            initialDelayString =
                    "${app.investigation.automation.initial-delay-ms:30000}"
    )
    public void recoverInvestigations() {

        try {

            log.debug(
                    "Checking for abandoned investigations"
            );

            queueService.recoverTimedOutInvestigations();

        } catch (RuntimeException ex) {

            log.error(
                    "Investigation recovery failed. Error: {}",
                    ex.getClass().getSimpleName()
            );
        }
    }
}