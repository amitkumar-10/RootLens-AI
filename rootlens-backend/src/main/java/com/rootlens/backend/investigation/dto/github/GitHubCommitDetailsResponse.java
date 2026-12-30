package com.rootlens.backend.investigation.dto.github;

import java.time.Instant;
import java.util.List;

public record GitHubCommitDetailsResponse(

        String sha,
        String message,
        String author,
        Instant committedAt,
        String commitUrl,

        int totalChanges,
        int additions,
        int deletions,

        List<com.rootlens.backend.investigation.dto.github.GitHubChangedFileResponse> files

) {
}