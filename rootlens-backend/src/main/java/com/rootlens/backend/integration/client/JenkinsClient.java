package com.rootlens.backend.integration.client;

import com.rootlens.backend.investigation.dto.jenkins.JenkinsBuildResponse;
import com.rootlens.backend.investigation.dto.jenkins.JenkinsBuildDetailsResponse;
import com.rootlens.backend.investigation.dto.jenkins.JenkinsBuildLogsResponse;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;

import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Component
public class JenkinsClient {

    private static final int BUILD_LIMIT = 5;
    private static final int MAX_LOG_BYTES = 128 * 1024;
    private static final int MAX_JSON_BYTES = 1024 * 1024;

    private final String allowedBaseUrl;
    private final JsonMapper jsonMapper;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    public JenkinsClient(
            @Value("${app.jenkins.base-url}") String allowedBaseUrl,
            JsonMapper jsonMapper) {

        this.allowedBaseUrl = allowedBaseUrl
                .trim()
                .replaceAll("/+$", "");

        this.jsonMapper = jsonMapper;
    }

    // 1. Verify Jenkins job access
    public void verifyJob(
            String baseUrl,
            String username,
            String apiToken,
            String jobName) {

        validateInputs(baseUrl, username, jobName);

        URI uri = buildJobUri(jobName)
                .pathSegment("api", "json")
                .queryParam("tree", "name")
                .build()
                .encode()
                .toUri();

        JsonNode response = executeJsonRequest(
                uri,
                username,
                apiToken
        );

        String responseName = response
                .path("name")
                .asString("");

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

    // 2. Fetch latest five Jenkins builds
    public List<JenkinsBuildResponse> getRecentBuilds(
            String baseUrl,
            String username,
            String apiToken,
            String jobName) {

        validateInputs(baseUrl, username, jobName);

        URI uri = buildJobUri(jobName)
                .pathSegment("api", "json")
                .queryParam(
                        "tree",
                        "builds[number,result,building,duration,"
                                + "timestamp,url]{0," + BUILD_LIMIT + "}"
                )
                .build()
                .encode()
                .toUri();

        JsonNode response = executeJsonRequest(
                uri,
                username,
                apiToken
        );

        JsonNode builds = response.path("builds");

        if (!builds.isArray()) {
            throw invalidJenkinsResponse();
        }

        List<JenkinsBuildResponse> result = new ArrayList<>();

        for (JsonNode build : builds) {

            if (result.size() >= BUILD_LIMIT) {
                break;
            }

            result.add(
                    new JenkinsBuildResponse(
                            build.path("number").asInt(),
                            getBuildResult(build),
                            build.path("building").asBoolean(),
                            build.path("duration").asLong(),
                            Instant.ofEpochMilli(
                                    build.path("timestamp").asLong()
                            ),
                            build.path("url").asString("")
                    )
            );
        }

        return result;
    }

    // 3. Fetch specific Jenkins build details
    public JenkinsBuildDetailsResponse getBuildDetails(
            String baseUrl,
            String username,
            String apiToken,
            String jobName,
            int buildNumber) {

        validateInputs(baseUrl, username, jobName);
        validateBuildNumber(buildNumber);

        URI uri = buildJobUri(jobName)
                .pathSegment(
                        String.valueOf(buildNumber),
                        "api",
                        "json"
                )
                .queryParam(
                        "tree",
                        "number,displayName,result,building,"
                                + "duration,estimatedDuration,"
                                + "timestamp,url,"
                                + "actions[lastBuiltRevision[SHA1]]"
                )
                .build()
                .encode()
                .toUri();

        JsonNode build = executeJsonRequest(
                uri,
                username,
                apiToken
        );

        if (build.path("number").asInt(-1) != buildNumber) {
            throw invalidJenkinsResponse();
        }

        String commitSha = extractCommitSha(build);

        return new JenkinsBuildDetailsResponse(
                build.path("number").asInt(),
                build.path("displayName").asString(""),
                getBuildResult(build),
                build.path("building").asBoolean(),
                build.path("duration").asLong(),
                build.path("estimatedDuration").asLong(),

                Instant.ofEpochMilli(
                        build.path("timestamp").asLong()
                ),

                build.path("url").asString(""),
                commitSha
        );
    }

    // 4. Fetch sanitized Jenkins build logs
    public JenkinsBuildLogsResponse getBuildLogs(
            String baseUrl,
            String username,
            String apiToken,
            String jobName,
            int buildNumber) {

        validateInputs(baseUrl, username, jobName);
        validateBuildNumber(buildNumber);

        URI uri = buildJobUri(jobName)
                .pathSegment(
                        String.valueOf(buildNumber),
                        "consoleText"
                )
                .build()
                .encode()
                .toUri();

        HttpRequest request = createRequest(
                uri,
                username,
                apiToken,
                "text/plain"
        );

        try {

            HttpResponse<InputStream> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofInputStream()
            );

            try (InputStream stream = response.body()) {

                validateResponseStatus(response.statusCode());

                byte[] bytes = stream.readNBytes(
                        MAX_LOG_BYTES + 1
                );

                boolean truncated =
                        bytes.length > MAX_LOG_BYTES;

                String logs = new String(
                        bytes,
                        0,
                        Math.min(bytes.length, MAX_LOG_BYTES),
                        StandardCharsets.UTF_8
                );

                String sanitizedLogs =
                        extractFailureSignals(logs);

                return new JenkinsBuildLogsResponse(
                        buildNumber,
                        sanitizedLogs,
                        truncated
                );
            }

        } catch (IOException ex) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Unable to retrieve Jenkins logs"
            );

        } catch (InterruptedException ex) {

            Thread.currentThread().interrupt();

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Jenkins log request interrupted"
            );
        }
    }

    // 5. Extract Git commit SHA from Jenkins build
    private String extractCommitSha(JsonNode build) {

        JsonNode actions = build.path("actions");

        if (!actions.isArray()) {
            return null;
        }

        for (JsonNode action : actions) {

            String sha = action
                    .path("lastBuiltRevision")
                    .path("SHA1")
                    .asString("");

            if (sha.matches("[a-fA-F0-9]{40}")) {
                return sha;
            }
        }

        return null;
    }

    // 6. Determine build result
    private String getBuildResult(JsonNode build) {

        if (build.path("building").asBoolean(false)) {
            return "IN_PROGRESS";
        }

        return build.path("result").asString("UNKNOWN");
    }

    // 7. Extract predefined failure indicators
    private String extractFailureSignals(String logs) {

        Set<String> signals = new LinkedHashSet<>();

        String normalized = logs.toLowerCase(Locale.ROOT);

        if (normalized.contains("build failure")) {
            signals.add("Build failure detected");
        }

        if (normalized.contains("compilation error")) {
            signals.add("Compilation error detected");
        }

        if (normalized.contains("there are test failures")) {
            signals.add("Automated tests failed");
        }

        if (normalized.contains("outofmemoryerror")) {
            signals.add("Java out of memory error detected");
        }

        if (normalized.contains("connection refused")) {
            signals.add("Connection refused");
        }

        if (normalized.contains("timed out") ||
                normalized.contains("timeout")) {

            signals.add("Timeout detected");
        }

        if (normalized.contains("permission denied")) {
            signals.add("Permission denied");
        }

        if (normalized.contains("no space left on device")) {
            signals.add("Disk space exhausted");
        }

        if (normalized.contains("authentication failed")) {
            signals.add("Authentication failure detected");
        }

        if (normalized.contains("deployment failed")) {
            signals.add("Deployment failure detected");
        }

        if (normalized.contains("could not resolve dependencies")) {
            signals.add("Dependency resolution failure");
        }

        if (normalized.contains("finished: failure")) {
            signals.add("Jenkins reported build failure");
        }

        if (normalized.contains("docker build failed")) {
            signals.add("Docker image build failed");
        }

        if (normalized.contains("failed to push")) {
            signals.add("Push operation failed");
        }

        if (normalized.contains("address already in use")) {
            signals.add("Application port already in use");
        }

        if (normalized.contains("application run failed")) {
            signals.add("Application startup failure");
        }

        if (normalized.contains("nullpointerexception")) {
            signals.add("NullPointerException detected");
        }

        if (signals.isEmpty()) {
            return "No recognized failure indicators found "
                    + "in inspected logs";
        }

        return String.join("\n", signals);
    }

    // 8. Build Jenkins job URL
    private UriComponentsBuilder buildJobUri(String jobName) {

        UriComponentsBuilder builder =
                UriComponentsBuilder.fromUriString(
                        allowedBaseUrl
                );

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

        return builder;
    }

    // 9. Create authenticated HTTP request
    private HttpRequest createRequest(
            URI uri,
            String username,
            String apiToken,
            String accept) {

        if (apiToken == null || apiToken.isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Jenkins API token is missing"
            );
        }

        String credentials = username + ":" + apiToken;

        String encodedCredentials = Base64.getEncoder()
                .encodeToString(
                        credentials.getBytes(
                                StandardCharsets.UTF_8
                        )
                );

        return HttpRequest.newBuilder()
                .uri(uri)
                .timeout(Duration.ofSeconds(15))
                .header(
                        "Authorization",
                        "Basic " + encodedCredentials
                )
                .header("Accept", accept)
                .header("User-Agent", "RootLens-AI")
                .GET()
                .build();
    }

    // 10. Execute Jenkins JSON API request
    private JsonNode executeJsonRequest(
            URI uri,
            String username,
            String apiToken) {

        HttpRequest request = createRequest(
                uri,
                username,
                apiToken,
                "application/json"
        );

        try {

            HttpResponse<InputStream> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofInputStream()
            );

            try (InputStream stream = response.body()) {

                validateResponseStatus(response.statusCode());

                byte[] bytes = stream.readNBytes(
                        MAX_JSON_BYTES + 1
                );

                if (bytes.length > MAX_JSON_BYTES) {

                    throw new ResponseStatusException(
                            HttpStatus.BAD_GATEWAY,
                            "Jenkins response exceeds size limit"
                    );
                }

                try {

                    JsonNode result = jsonMapper.readTree(bytes);

                    if (result == null || !result.isObject()) {
                        throw invalidJenkinsResponse();
                    }

                    return result;

                } catch (JacksonException ex) {

                    throw invalidJenkinsResponse();
                }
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
                    "Jenkins request interrupted"
            );
        }
    }

    // 11. Validate HTTP response status
    private void validateResponseStatus(int statusCode) {

        switch (statusCode) {

            case 200 -> {
                return;
            }

            case 401 -> throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid Jenkins credentials"
            );

            case 403 -> throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Jenkins access denied"
            );

            case 404 -> throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Jenkins job or build not found"
            );

            case 429 -> throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Jenkins rate limit exceeded"
            );

            default -> throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Jenkins API request failed"
            );
        }
    }

    // 12. Validate Jenkins server URL and configuration
    private void validateInputs(
            String baseUrl,
            String username,
            String jobName) {

        if (baseUrl == null || baseUrl.isBlank() ||
                username == null || username.isBlank() ||
                jobName == null || jobName.isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Jenkins configuration is incomplete"
            );
        }

        String normalizedUrl = baseUrl
                .trim()
                .replaceAll("/+$", "");

        if (!allowedBaseUrl.equals(normalizedUrl)) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Jenkins server URL is not allowed"
            );
        }

        if (username.contains(":")) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid Jenkins username"
            );
        }
    }

    // 13. Validate Jenkins build number
    private void validateBuildNumber(int buildNumber) {

        if (buildNumber <= 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid Jenkins build number"
            );
        }
    }

    // 14. Invalid Jenkins API response
    private ResponseStatusException invalidJenkinsResponse() {

        return new ResponseStatusException(
                HttpStatus.BAD_GATEWAY,
                "Invalid Jenkins API response"
        );
    }
}