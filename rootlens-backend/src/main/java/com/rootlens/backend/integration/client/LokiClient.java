package com.rootlens.backend.integration.client;

import com.rootlens.backend.investigation.dto.loki.LokiLogResponse;
import com.rootlens.backend.investigation.dto.loki.LokiErrorFrequencyResponse;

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

import java.time.Duration;
import java.time.Instant;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class LokiClient {

    private static final int MAX_LOGS = 50;

    private static final int MAX_RESPONSE_BYTES =
            2 * 1024 * 1024;

    private static final int WINDOW_SECONDS = 600;

    private static final Pattern EXCEPTION_PATTERN =
            Pattern.compile(
                    "\\b([A-Za-z_$][A-Za-z0-9_$]{0,100}"
                            + "(?:Exception|Error))\\b"
            );

    private final String allowedBaseUrl;
    private final JsonMapper jsonMapper;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    public LokiClient(
            @Value("${app.loki.base-url}") String allowedBaseUrl,
            JsonMapper jsonMapper) {

        this.allowedBaseUrl = allowedBaseUrl
                .trim()
                .replaceAll("/+$", "");

        this.jsonMapper = jsonMapper;
    }

    // 1. Verify Loki application stream
    public void verifyApplication(
            String baseUrl,
            String application,
            String token) {

        validateInputs(baseUrl, application);

        Instant end = Instant.now();
        Instant start = end.minusSeconds(86400);

        String query = buildSelector(application);

        JsonNode results = executeRangeQuery(
                query,
                start,
                end,
                1,
                token
        );

        for (JsonNode stream : results) {

            if (!stream.path("values").isEmpty()) {
                return;
            }
        }

        throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "No Loki application logs found in the last 24 hours"
        );
    }

    // 2. Retrieve application logs
    public LokiLogResponse getApplicationLogs(
            String baseUrl,
            String application,
            String token,
            Instant incidentTime) {

        validateInputs(baseUrl, application);

        String query = buildSelector(application);

        return fetchLogs(
                application,
                query,
                incidentTime,
                token
        );
    }

    // 3. Retrieve exception and error logs
    public LokiLogResponse getExceptionLogs(
            String baseUrl,
            String application,
            String token,
            Instant incidentTime) {

        validateInputs(baseUrl, application);

        String query = buildSelector(application)
                + " |~ \"(?i)(exception|error|fatal|"
                + "caused by|connection refused|timeout)\"";

        return fetchLogs(
                application,
                query,
                incidentTime,
                token
        );
    }

    // 4. Count error entries
    public LokiErrorFrequencyResponse getErrorFrequency(
            String baseUrl,
            String application,
            String token,
            Instant incidentTime) {

        validateInputs(baseUrl, application);

        String selector = buildSelector(application);

        String query =
                "sum(count_over_time("
                        + selector
                        + " |~ \"(?i)(error|exception|fatal)\" [10m]))"
                        + " or "
                        + "(0 * sum(count_over_time("
                        + selector
                        + " [10m])))";

        URI uri = UriComponentsBuilder
                .fromUriString(allowedBaseUrl)
                .pathSegment("loki", "api", "v1", "query")
                .queryParam("query", "{query}")
                .queryParam("time", "{time}")
                .encode()
                .buildAndExpand(
                        query,
                        incidentTime.toString()
                )
                .toUri();

        JsonNode data = executeRequest(uri, token);

        if (!"vector".equals(
                data.path("resultType").asString("")
        )) {
            throw invalidResponse();
        }

        JsonNode result = data.path("result");

        if (!result.isArray()) {
            throw invalidResponse();
        }

        long errorCount = 0;
        boolean dataAvailable = !result.isEmpty();

        if (dataAvailable) {

            String value = result.path(0)
                    .path("value")
                    .path(1)
                    .asString("");

            try {

                errorCount = new java.math.BigDecimal(value)
                        .longValueExact();

                if (errorCount < 0) {
                    throw invalidResponse();
                }

            } catch (NumberFormatException |
                     ArithmeticException ex) {

                throw invalidResponse();
            }
        }

        return new LokiErrorFrequencyResponse(
                application,
                incidentTime.minusSeconds(WINDOW_SECONDS),
                incidentTime,
                errorCount,
                dataAvailable
        );
    }

    // 5. Common log retrieval
    private LokiLogResponse fetchLogs(
            String application,
            String query,
            Instant incidentTime,
            String token) {

        Instant start = incidentTime.minusSeconds(
                WINDOW_SECONDS
        );

        Instant end = incidentTime.plusNanos(1);

        JsonNode streams = executeRangeQuery(
                query,
                start,
                end,
                MAX_LOGS + 1,
                token
        );

        List<LokiLogResponse.LogEntry> logs =
                new ArrayList<>();

        for (JsonNode stream : streams) {

            JsonNode values = stream.path("values");

            if (!values.isArray()) {
                throw invalidResponse();
            }

            for (JsonNode entry : values) {

                String timestamp = entry.path(0)
                        .asString("");

                String rawLog = entry.path(1)
                        .asString("");

                logs.add(
                        new LokiLogResponse.LogEntry(
                                parseTimestamp(timestamp),
                                detectLogLevel(rawLog),
                                extractException(rawLog),
                                summarizeLog(rawLog)
                        )
                );
            }
        }

        logs.sort(
                Comparator.comparing(
                        LokiLogResponse.LogEntry::timestamp
                ).reversed()
        );

        boolean truncated = logs.size() > MAX_LOGS;

        List<LokiLogResponse.LogEntry> limitedLogs =
                logs.stream()
                        .limit(MAX_LOGS)
                        .toList();

        return new LokiLogResponse(
                application,
                start,
                incidentTime,
                limitedLogs.size(),
                truncated,
                limitedLogs
        );
    }

    // 6. Execute Loki range query
    private JsonNode executeRangeQuery(
            String query,
            Instant start,
            Instant end,
            int limit,
            String token) {

        URI uri = UriComponentsBuilder
                .fromUriString(allowedBaseUrl)
                .pathSegment(
                        "loki",
                        "api",
                        "v1",
                        "query_range"
                )
                .queryParam("query", "{query}")
                .queryParam("start", "{start}")
                .queryParam("end", "{end}")
                .queryParam("limit", limit)
                .queryParam("direction", "backward")
                .encode()
                .buildAndExpand(
                        query,
                        start.toString(),
                        end.toString()
                )
                .toUri();

        JsonNode data = executeRequest(uri, token);

        if (!"streams".equals(
                data.path("resultType").asString("")
        )) {
            throw invalidResponse();
        }

        JsonNode results = data.path("result");

        if (!results.isArray()) {
            throw invalidResponse();
        }

        return results;
    }

    // 7. Execute authenticated HTTP request
    private JsonNode executeRequest(
            URI uri,
            String token) {

        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(uri)
                .timeout(Duration.ofSeconds(15))
                .header("Accept", "application/json")
                .header("User-Agent", "RootLens-AI")
                .GET();

        if (token != null && !token.isBlank()) {

            builder.header(
                    "Authorization",
                    "Bearer " + token
            );
        }

        try {

            HttpResponse<InputStream> response = httpClient.send(
                    builder.build(),
                    HttpResponse.BodyHandlers.ofInputStream()
            );

            try (InputStream stream = response.body()) {

                validateResponseStatus(response.statusCode());

                byte[] bytes = stream.readNBytes(
                        MAX_RESPONSE_BYTES + 1
                );

                if (bytes.length > MAX_RESPONSE_BYTES) {

                    throw new ResponseStatusException(
                            HttpStatus.BAD_GATEWAY,
                            "Loki response exceeds size limit"
                    );
                }

                JsonNode root = jsonMapper.readTree(bytes);

                if (root == null ||
                        !"success".equals(
                                root.path("status").asString("")
                        )) {

                    throw invalidResponse();
                }

                return root.path("data");
            }

        } catch (JacksonException ex) {

            throw invalidResponse();

        } catch (IOException ex) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Unable to connect to Loki"
            );

        } catch (InterruptedException ex) {

            Thread.currentThread().interrupt();

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Loki request interrupted"
            );
        }
    }

    // 8. Extract recognized Java exception names
    private String extractException(String log) {

        Matcher matcher = EXCEPTION_PATTERN.matcher(log);

        while (matcher.find()) {

            String exception = matcher.group(1);

            switch (exception) {

                case "NullPointerException":
                case "IllegalArgumentException":
                case "IllegalStateException":
                case "OutOfMemoryError":
                case "StackOverflowError":
                case "SQLException":
                case "SQLTransientConnectionException":
                case "PSQLException":
                case "JDBCConnectionException":
                case "SocketTimeoutException":
                case "ConnectException":
                case "TimeoutException":
                case "DataAccessException":
                case "DataIntegrityViolationException":
                case "AuthenticationException":
                case "AccessDeniedException":
                case "RuntimeException":
                case "IOException":
                case "ClassNotFoundException":
                case "BeanCreationException":
                    return exception;
            }
        }

        return null;
    }

    // 9. Detect log severity
    private String detectLogLevel(String log) {

        String value = log.toUpperCase(Locale.ROOT);

        if (value.contains("FATAL")) {
            return "FATAL";
        }

        if (value.contains("ERROR")) {
            return "ERROR";
        }

        if (value.contains("WARN")) {
            return "WARN";
        }

        if (value.contains("INFO")) {
            return "INFO";
        }

        if (value.contains("DEBUG")) {
            return "DEBUG";
        }

        if (value.contains("EXCEPTION")) {
            return "ERROR";
        }

        return "UNKNOWN";
    }

    // 10. Generate controlled log summaries
    private String summarizeLog(String log) {

        String value = log.toLowerCase(Locale.ROOT);

        if (value.contains("connection is not available")
                || value.contains("connection pool exhausted")) {

            return "Database connection pool unavailable";
        }

        if (value.contains("connection refused")) {
            return "Connection refused by downstream service";
        }

        if (value.contains("nullpointerexception")) {
            return "Null reference encountered";
        }

        if (value.contains("outofmemoryerror")) {
            return "JVM memory exhaustion detected";
        }

        if (value.contains("stackOverflowError"
                .toLowerCase(Locale.ROOT))) {

            return "Stack overflow detected";
        }

        if (value.contains("deadlock")) {
            return "Possible deadlock detected";
        }

        if (value.contains("duplicate key")) {
            return "Duplicate database key detected";
        }

        if (value.contains("password authentication failed")) {
            return "Database authentication failure";
        }

        if (value.contains("timed out")
                || value.contains("timeout")) {

            return "Timeout indicator detected";
        }

        if (value.contains("permission denied")
                || value.contains("access denied")) {

            return "Access denied";
        }

        if (value.contains("no space left on device")) {
            return "Disk space exhausted";
        }

        if (value.contains("application run failed")) {
            return "Application startup failure";
        }

        if (value.contains("address already in use")) {
            return "Application port already occupied";
        }

        if (value.contains("bad gateway")) {
            return "Upstream gateway failure";
        }

        if (value.contains("service unavailable")) {
            return "Service unavailable";
        }

        if (value.contains("caused by")) {
            return "Exception cause reported";
        }

        if (value.contains("exception")) {
            return "Application exception detected";
        }

        if (value.contains("error")) {
            return "Application error indicator detected";
        }

        return "Application log entry";
    }

    // 11. Build authorized Loki selector
    private String buildSelector(String application) {

        return "{application=\"" + application + "\"}";
    }

    // 12. Convert Loki nanosecond timestamp
    private Instant parseTimestamp(String timestamp) {

        try {

            long nanos = Long.parseLong(timestamp);

            return Instant.ofEpochSecond(
                    nanos / 1_000_000_000L,
                    nanos % 1_000_000_000L
            );

        } catch (NumberFormatException ex) {

            throw invalidResponse();
        }
    }

    // 13. Validate integration configuration
    private void validateInputs(
            String baseUrl,
            String application) {

        if (baseUrl == null ||
                !allowedBaseUrl.equals(
                        baseUrl.trim().replaceAll("/+$", "")
                )) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Loki URL is not allowed"
            );
        }

        if (application == null ||
                !application.matches("[A-Za-z0-9_.-]{1,150}")) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid Loki application"
            );
        }
    }

    // 14. Validate HTTP response
    private void validateResponseStatus(int status) {

        switch (status) {

            case 200 -> {
                return;
            }

            case 401, 403 -> throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Loki authentication failed"
            );

            case 429 -> throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Loki rate limit exceeded"
            );

            default -> throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Loki API request failed"
            );
        }
    }

    private ResponseStatusException invalidResponse() {

        return new ResponseStatusException(
                HttpStatus.BAD_GATEWAY,
                "Invalid Loki response"
        );
    }
}