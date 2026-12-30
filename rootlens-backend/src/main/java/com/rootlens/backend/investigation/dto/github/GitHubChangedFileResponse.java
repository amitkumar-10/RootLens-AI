package com.rootlens.backend.investigation.dto.github;

public record GitHubChangedFileResponse(

        String filename,
        String status,
        int additions,
        int deletions,
        int changes

) {
}