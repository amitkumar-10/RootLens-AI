package com.rootlens.backend.investigation.dto.loki;

import java.time.Instant;

public record LokiErrorFrequencyResponse(

        String application,
        Instant startTime,
        Instant endTime,
        long errorCount,
        boolean dataAvailable

) {
}