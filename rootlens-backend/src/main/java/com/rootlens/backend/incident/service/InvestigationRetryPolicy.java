package com.rootlens.backend.investigation.service;

import com.rootlens.backend.investigation.config
        .InvestigationAutomationProperties;

import lombok.RequiredArgsConstructor;

import org.springframework.dao.TransientDataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.concurrent.TimeoutException;

@Component
@RequiredArgsConstructor
public class InvestigationRetryPolicy {

    private final InvestigationAutomationProperties properties;

    // Check whether an investigation can be retried
    public boolean shouldRetry(
            Throwable exception,
            int currentRetryCount) {

        if (currentRetryCount >= properties.getMaxRetries()) {
            return false;
        }

        return isTransientFailure(exception);
    }

    // Calculate exponential retry delay
    public long calculateDelaySeconds(int currentRetryCount) {

        if (currentRetryCount < 0 || currentRetryCount > 5) {

            throw new IllegalArgumentException(
                    "Invalid retry count"
            );
        }

        long baseDelay = properties.getRetryDelaySeconds();

        long multiplier = 1L << currentRetryCount;

        return Math.min(baseDelay, 900L) * multiplier
                > 900L
                ? 900L
                : baseDelay * multiplier;
    }

    // Identify temporary failures
    private boolean isTransientFailure(Throwable exception) {

        Throwable current = exception;

        int depth = 0;

        while (current != null && depth < 10) {

            if (current instanceof RestClientResponseException ex) {

                return isRetryableStatus(
                        ex.getStatusCode().value()
                );
            }

            if (current instanceof ResponseStatusException ex) {

                return isRetryableStatus(
                        ex.getStatusCode().value()
                );
            }

            if (current instanceof SocketTimeoutException
                    || current instanceof ConnectException
                    || current instanceof HttpTimeoutException
                    || current instanceof TimeoutException
                    || current instanceof TransientDataAccessException) {

                return true;
            }

            current = current.getCause();

            depth++;
        }

        return false;
    }

    // Retryable HTTP status codes
    private boolean isRetryableStatus(int status) {

        return switch (status) {

            case 408, 429, 500, 502, 503, 504 -> true;

            default -> false;
        };
    }
}