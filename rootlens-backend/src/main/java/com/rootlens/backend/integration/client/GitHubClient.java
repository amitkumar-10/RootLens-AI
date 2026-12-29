package com.rootlens.backend.integration.client;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

@Component
public class GitHubClient {

    public static final String BASE_URL =
            "https://api.github.com";

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    // Verify repository and branch access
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

        HttpRequest request = HttpRequest.newBuilder()
                .uri(uri)
                .timeout(Duration.ofSeconds(10))
                .header("Authorization", "Bearer " + accessToken)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "RootLens-AI")
                .GET()
                .build();

        try {

            HttpResponse<Void> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.discarding()
            );

            switch (response.statusCode()) {

                case 200 -> {
                    return;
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
                        HttpStatus.BAD_REQUEST,
                        "Repository or branch not found or inaccessible"
                );

                case 429 -> throw new ResponseStatusException(
                        HttpStatus.TOO_MANY_REQUESTS,
                        "GitHub rate limit exceeded"
                );

                default -> throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "GitHub verification failed"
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
                    "GitHub verification interrupted"
            );
        }
    }

    private void validateInputs(
            String owner,
            String repository,
            String branch,
            String accessToken) {

        if (!owner.matches("[A-Za-z0-9-]+")
                || !repository.matches("[A-Za-z0-9._-]+")
                || repository.equals(".")
                || repository.equals("..")
                || branch.equals(".")
                || branch.equals("..")
                || !accessToken.matches("[A-Za-z0-9_]+")) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid GitHub integration details"
            );
        }
    }
}