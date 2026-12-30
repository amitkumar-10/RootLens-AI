package com.rootlens.backend.investigation.dto.jenkins;

public record JenkinsBuildLogsResponse(

        int buildNumber,
        String logs,
        boolean truncated

) {
}