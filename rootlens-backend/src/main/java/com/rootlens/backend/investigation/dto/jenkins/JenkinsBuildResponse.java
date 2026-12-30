package com.rootlens.backend.investigation.dto.jenkins;

import java.time.Instant;

public record JenkinsBuildResponse(

        int buildNumber,
        String result,
        boolean building,
        long durationMillis,
        Instant startedAt,
        String buildUrl

) {
}