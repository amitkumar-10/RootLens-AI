package com.rootlens.backend.investigation.dto.github;

public record GitHubRepositoryConfig(

        String owner,
        String repository,
        String branch

) {
}