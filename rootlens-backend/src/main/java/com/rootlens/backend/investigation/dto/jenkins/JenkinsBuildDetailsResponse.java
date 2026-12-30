package com.rootlens.backend.investigation.dto.jenkins;

import java.time.Instant;

public record JenkinsBuildDetailsResponse(

        int buildNumber,
        String displayName,
        String result,
        boolean building,
        long durationMillis,
        long estimatedDurationMillis,
        Instant startedAt,
        String buildUrl,
        String commitSha

) {
}