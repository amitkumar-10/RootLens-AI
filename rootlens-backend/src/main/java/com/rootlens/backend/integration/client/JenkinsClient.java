package com.rootlens.backend.integration.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;

@Component
public class JenkinsClient {

    private final String allowedBaseUrl;
    private final JsonMapper jsonMapper;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    public JenkinsClient(
            @Value("${app.jenkins.base-url}") String allowedBaseUrl,
            JsonMapper jsonMapper) {

        this.allowedBaseUrl = allowedBaseUrl.replaceAll("/+$", "");
        this.jsonMapper = jsonMapper;
    }

    // Verify Jenkins job access
    public void verifyJob(
            String baseUrl,
            String username,
            String apiToken,
            String jobName) {

        validateInputs(baseUrl, username, jobName);

        // Build Jenkins job URL
        UriComponentsBuilder builder =
                UriComponentsBuilder.fromUriString(allowedBaseUrl);

        for (String segment : jobName.split("/", -1)) {

            if (segment.isBlank()
                    || segment.equals(".")
                    || segment.equals("..")
                    || !segment.matches("[A-Za-z0-9._ -]+")) {

                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Invalid Jenkins job name"
                );
            }

            builder.pathSegment("job", segment);
        }

        URI uri = builder
                .pathSegment("api", "json")
                .queryParam("tree", "name")
                .build()
                .encode()
                .toUri();

        // Prepare Basic authentication
        String credentials = username + ":" + apiToken;

        String encodedCredentials = Base64.getEncoder()
                .encodeToString(
                        credentials.getBytes(StandardCharsets.UTF_8)
                );

        HttpRequest request = HttpRequest.newBuilder()
                .uri(uri)
                .timeout(Duration.ofSeconds(10))
                .header(
                        "Authorization",
                        "Basic " + encodedCredentials
                )
                .header("Accept", "application/json")
                .GET()
                .build();

        try {

            HttpResponse<String> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofString()
            );

            switch (response.statusCode()) {

                case 200 -> {

                    String responseName;

                    try {
                        responseName = jsonMapper
                                .readTree(response.body())
                                .path("name")
                                .asString("");

                    } catch (tools.jackson.core.JacksonException ex) {

                        throw new ResponseStatusException(
                                HttpStatus.BAD_GATEWAY,
                                "Invalid Jenkins API response"
                        );
                    }

                    String expectedName = jobName.substring(
                            jobName.lastIndexOf('/') + 1
                    );

                    if (!expectedName.equals(responseName)) {

                        throw new ResponseStatusException(
                                HttpStatus.BAD_GATEWAY,
                                "Unexpected Jenkins job response"
                        );
                    }
                }

                case 401 -> throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Invalid Jenkins credentials"
                );

                case 403 -> throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Jenkins access denied"
                );

                case 404 -> throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Jenkins job not found or inaccessible"
                );

                default -> throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "Jenkins connection verification failed"
                );
            }

        } catch (IOException ex) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Unable to connect to Jenkins"
            );

        } catch (InterruptedException ex) {

            Thread.currentThread().interrupt();

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Jenkins connection interrupted"
            );
        }
    }

    // Validate server URL and username
    private void validateInputs(
            String baseUrl,
            String username,
            String jobName) {

        String normalizedUrl = baseUrl.replaceAll("/+$", "");

        if (!allowedBaseUrl.equals(normalizedUrl)) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Jenkins server URL is not allowed"
            );
        }

        if (username.contains(":") || jobName.isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid Jenkins configuration"
            );
        }
    }
}