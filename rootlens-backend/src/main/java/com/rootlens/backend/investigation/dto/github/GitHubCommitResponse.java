package com.rootlens.backend.investigation.dto.github;

import java.time.Instant;

public record GitHubCommitResponse(

        String sha,
        String message,
        String author,
        Instant committedAt,
        String commitUrl

) {
}