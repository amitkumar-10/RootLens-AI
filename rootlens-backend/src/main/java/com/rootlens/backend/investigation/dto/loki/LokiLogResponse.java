package com.rootlens.backend.investigation.dto.loki;

import java.time.Instant;
import java.util.List;

public record LokiLogResponse(

        String application,
        Instant startTime,
        Instant endTime,
        int returnedLogs,
        boolean truncated,
        List<LogEntry> logs

) {

    public record LogEntry(

            Instant timestamp,
            String level,
            String exceptionType,
            String message

    ) {
    }
}