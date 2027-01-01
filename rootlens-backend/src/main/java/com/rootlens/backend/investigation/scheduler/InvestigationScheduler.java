package com.rootlens.backend.investigation.scheduler;

import com.rootlens.backend.investigation.config.InvestigationAutomationProperties;
import com.rootlens.backend.investigation.worker.InvestigationWorker;

import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@ConditionalOnProperty(
        prefix = "app.investigation.automation",
        name = "enabled",
        havingValue = "true"
)
public class InvestigationScheduler {

    private final InvestigationWorker investigationWorker;

    private final ThreadPoolTaskExecutor investigationExecutor;

    private final InvestigationAutomationProperties properties;

    public InvestigationScheduler(

            InvestigationWorker investigationWorker,

            @Qualifier("investigationExecutor")
            ThreadPoolTaskExecutor investigationExecutor,

            InvestigationAutomationProperties properties) {

        this.investigationWorker = investigationWorker;

        this.investigationExecutor = investigationExecutor;

        this.properties = properties;
    }

    // Check pending incidents periodically
    @Scheduled(
            fixedDelayString =
                    "${app.investigation.automation.poll-interval-ms:10000}",

            initialDelayString =
                    "${app.investigation.automation.initial-delay-ms:30000}"
    )
    public void scheduleInvestigations() {

        try {

            int activeWorkers =
                    investigationExecutor.getActiveCount();

            int availableWorkers =
                    properties.getMaxConcurrent() - activeWorkers;

            // All workers are currently busy
            if (availableWorkers <= 0) {

                log.debug(
                        "All investigation workers are busy"
                );

                return;
            }

            log.debug(
                    "Checking investigation queue. "
                            + "Active workers: {}, Available workers: {}",
                    activeWorkers,
                    availableWorkers
            );

            // Submit tasks to available worker threads
            for (int i = 0; i < availableWorkers; i++) {

                try {

                    investigationExecutor.execute(
                            this::executeWorker
                    );

                } catch (TaskRejectedException ex) {

                    log.debug(
                            "Investigation executor is at capacity"
                    );

                    break;
                }
            }

        } catch (RuntimeException ex) {

            log.error(
                    "Investigation scheduler failed: {}",
                    ex.getClass().getSimpleName()
            );
        }
    }

    // Execute worker independently
    private void executeWorker() {

        try {

            investigationWorker.processNextIncident();

        } catch (RuntimeException ex) {

            log.error(
                    "Background worker failed. "
                            + "Thread: {}, Error: {}",
                    Thread.currentThread().getName(),
                    ex.getClass().getSimpleName()
            );
        }
    }
}