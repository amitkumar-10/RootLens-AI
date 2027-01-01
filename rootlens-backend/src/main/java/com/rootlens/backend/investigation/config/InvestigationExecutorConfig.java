package com.rootlens.backend.investigation.config;

import lombok.RequiredArgsConstructor;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

@Configuration
@RequiredArgsConstructor
public class InvestigationExecutorConfig {

    private final InvestigationAutomationProperties properties;

    @Bean(name = "investigationExecutor")
    public ThreadPoolTaskExecutor investigationExecutor() {

        ThreadPoolTaskExecutor executor =
                new ThreadPoolTaskExecutor();

        executor.setCorePoolSize(
                properties.getMaxConcurrent()
        );

        executor.setMaxPoolSize(
                properties.getMaxConcurrent()
        );

        executor.setQueueCapacity(0);

        executor.setThreadNamePrefix(
                "rootlens-investigation-"
        );

        executor.setRejectedExecutionHandler(
                new ThreadPoolExecutor.AbortPolicy()
        );

        executor.setWaitForTasksToCompleteOnShutdown(true);

        executor.setAwaitTerminationSeconds(30);

        return executor;
    }
}