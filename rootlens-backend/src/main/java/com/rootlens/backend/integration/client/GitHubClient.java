package com.rootlens.backend.integration.client;

import com.rootlens.backend.investigation.dto.github.GitHubChangedFileResponse;
import com.rootlens.backend.investigation.dto.github.GitHubCommitDetailsResponse;
import com.rootlens.backend.investigation.dto.github.GitHubCommitResponse;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Component
@RequiredArgsConstructor
public class GitHubClient {

    public static final String BASE_URL =
            "https://api.github.com";

    private static final int COMMIT_LIMIT = 5;
    private static final int FILE_LIMIT = 30;

    private final JsonMapper jsonMapper;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    // 1. Verify repository and branch access
    public void verifyRepository(
            String owner,
            String repository,
            String branch,
            String accessToken) {

        validateInputs(owner, repository, branch, accessToken);

        URI uri = UriComponentsBuilder
                .fromUriString(BASE_URL)
                .pathSegment(
                        "repos",
                        "{owner}",
                        "{repository}",
                        "branches",
                        "{branch}"
                )
                .encode()
                .buildAndExpand(owner, repository, branch)
                .toUri();

        executeRequest(uri, accessToken);
    }

    // 2. Fetch latest five commits
    public List<GitHubCommitResponse> getRecentCommits(
            String owner,
            String repository,
            String branch,
            String accessToken) {

        validateInputs(owner, repository, branch, accessToken);

        URI uri = UriComponentsBuilder
                .fromUriString(BASE_URL)
                .pathSegment(
                        "repos",
                        "{owner}",
                        "{repository}",
                        "commits"
                )
                .queryParam("sha", "{branch}")
                .queryParam("per_page", COMMIT_LIMIT)
                .encode()
                .buildAndExpand(owner, repository, branch)
                .toUri();

        JsonNode response = executeRequest(uri, accessToken);

        if (!response.isArray()) {
            throw invalidResponse();
        }

        List<GitHubCommitResponse> commits = new ArrayList<>();

        for (JsonNode node : response) {

            JsonNode commit = node.path("commit");

            commits.add(
                    new GitHubCommitResponse(
                            node.path("sha").asString(""),
                            truncate(
                                    commit.path("message")
                                            .asString(""),
                                    500
                            ),
                            commit.path("author")
                                    .path("name")
                                    .asString("Unknown"),
                            parseDate(
                                    commit.path("committer")
                                            .path("date")
                                            .asString("")
                            ),
                            node.path("html_url").asString("")
                    )
            );
        }

        return commits;
    }

    // 3. Fetch specific commit details
    public GitHubCommitDetailsResponse getCommitDetails(
            String owner,
            String repository,
            String branch,
            String sha,
            String accessToken) {

        validateInputs(owner, repository, branch, accessToken);

        validateCommitSha(sha);

        URI uri = UriComponentsBuilder
                .fromUriString(BASE_URL)
                .pathSegment(
                        "repos",
                        "{owner}",
                        "{repository}",
                        "commits",
                        "{sha}"
                )
                .queryParam("per_page", FILE_LIMIT)
                .encode()
                .buildAndExpand(owner, repository, sha)
                .toUri();

        JsonNode response = executeRequest(uri, accessToken);

        JsonNode commit = response.path("commit");
        JsonNode stats = response.path("stats");

        List<GitHubChangedFileResponse> files =
                new ArrayList<>();

        for (JsonNode file : response.path("files")) {

            if (files.size() >= FILE_LIMIT) {
                break;
            }

            files.add(
                    new GitHubChangedFileResponse(
                            file.path("filename").asString(""),
                            file.path("status").asString(""),
                            file.path("additions").asInt(0),
                            file.path("deletions").asInt(0),
                            file.path("changes").asInt(0)
                    )
            );
        }

        return new GitHubCommitDetailsResponse(
                response.path("sha").asString(""),

                truncate(
                        commit.path("message").asString(""),
                        500
                ),

                commit.path("author")
                        .path("name")
                        .asString("Unknown"),

                parseDate(
                        commit.path("committer")
                                .path("date")
                                .asString("")
                ),

                response.path("html_url").asString(""),

                stats.path("total").asInt(0),
                stats.path("additions").asInt(0),
                stats.path("deletions").asInt(0),

                files
        );
    }

    // 4. Fetch changed files
    public List<GitHubChangedFileResponse> getChangedFiles(
            String owner,
            String repository,
            String branch,
            String sha,
            String accessToken) {

        return getCommitDetails(
                owner,
                repository,
                branch,
                sha,
                accessToken
        ).files();
    }

    // 5. Common GitHub HTTP request
    private JsonNode executeRequest(
            URI uri,
            String accessToken) {

        HttpRequest request = HttpRequest.newBuilder()
                .uri(uri)
                .timeout(Duration.ofSeconds(10))
                .header(
                        "Authorization",
                        "Bearer " + accessToken
                )
                .header(
                        "Accept",
                        "application/vnd.github+json"
                )
                .header("User-Agent", "RootLens-AI")
                .GET()
                .build();

        try {

            HttpResponse<String> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofString()
            );

            switch (response.statusCode()) {

                case 200 -> {
                    try {
                        return jsonMapper.readTree(response.body());
                    } catch (RuntimeException ex) {
                        throw invalidResponse();
                    }
                }

                case 401 -> throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Invalid or expired GitHub token"
                );

                case 403 -> throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "GitHub access denied or rate limit exceeded"
                );

                case 404 -> throw new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "GitHub resource not found or inaccessible"
                );

                case 429 -> throw new ResponseStatusException(
                        HttpStatus.TOO_MANY_REQUESTS,
                        "GitHub rate limit exceeded"
                );

                default -> throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "GitHub API request failed"
                );
            }

        } catch (IOException ex) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Unable to connect to GitHub"
            );

        } catch (InterruptedException ex) {

            Thread.currentThread().interrupt();

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "GitHub request interrupted"
            );
        }
    }

    // 6. Validate repository information
    private void validateInputs(
            String owner,
            String repository,
            String branch,
            String accessToken) {

        if (owner == null ||
                repository == null ||
                branch == null ||
                accessToken == null ||
                !owner.matches("[A-Za-z0-9-]+") ||
                !repository.matches("[A-Za-z0-9._-]+") ||
                repository.equals(".") ||
                repository.equals("..") ||
                branch.isBlank() ||
                branch.equals(".") ||
                branch.equals("..") ||
                !accessToken.matches("[A-Za-z0-9_]+")) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid GitHub integration details"
            );
        }
    }

    // 7. Validate commit SHA
    private void validateCommitSha(String sha) {

        if (sha == null ||
                !sha.matches("[a-fA-F0-9]{40}")) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid GitHub commit SHA"
            );
        }
    }

    // 8. Limit commit message length
    private String truncate(String value, int maxLength) {

        if (value == null) {
            return "";
        }

        return value.length() <= maxLength
                ? value
                : value.substring(0, maxLength);
    }

    // 9. Parse GitHub timestamp
    private Instant parseDate(String value) {

        try {
            return Instant.parse(value);
        } catch (java.time.format.DateTimeParseException ex) {
            throw invalidResponse();
        }
    }

    // 10. Invalid GitHub response
    private ResponseStatusException invalidResponse() {

        return new ResponseStatusException(
                HttpStatus.BAD_GATEWAY,
                "Invalid response received from GitHub"
        );
    }
}