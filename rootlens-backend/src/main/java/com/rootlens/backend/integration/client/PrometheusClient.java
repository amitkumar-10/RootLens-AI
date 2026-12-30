package com.rootlens.backend.integration.client;

import com.rootlens.backend.investigation.dto.prometheus.PrometheusMetricResponse;
import com.rootlens.backend.investigation.enums.PrometheusMetricType;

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
import java.util.List;

@Component
public class PrometheusClient {

    private static final int MAX_RESULTS = 50;
    private static final int MAX_RESPONSE_BYTES = 1024 * 1024;

    private final String allowedBaseUrl;
    private final JsonMapper jsonMapper;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    public PrometheusClient(
            @Value("${app.prometheus.base-url}") String allowedBaseUrl,
            JsonMapper jsonMapper) {

        this.allowedBaseUrl = allowedBaseUrl
                .trim()
                .replaceAll("/+$", "");

        this.jsonMapper = jsonMapper;
    }

    // 1. Verify Prometheus target
    public void verifyTarget(
            String baseUrl,
            String job,
            String token) {

        validateInputs(baseUrl, job);

        String query = "up{job=\"" + job + "\"}";

        JsonNode results = executeQuery(
                query,
                Instant.now(),
                token
        );

        for (JsonNode result : results) {

            String value = result.path("value")
                    .path(1)
                    .asString("");

            if ("1".equals(value)) {
                return;
            }
        }

        throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Prometheus target is missing or down"
        );
    }

    // 2. Retrieve investigation metrics
    public PrometheusMetricResponse getMetrics(
            String baseUrl,
            String job,
            String token,
            PrometheusMetricType type,
            Instant evaluatedAt) {

        validateInputs(baseUrl, job);

        String query = buildQuery(type, job);

        JsonNode results = executeQuery(
                query,
                evaluatedAt,
                token
        );

        List<PrometheusMetricResponse.MetricValue> values =
                new ArrayList<>();

        for (JsonNode result : results) {

            if (values.size() >= MAX_RESULTS) {
                break;
            }

            JsonNode metric = result.path("metric");

            String rawValue = result.path("value")
                    .path(1)
                    .asString("");

            double value;

            try {
                value = Double.parseDouble(rawValue);
            } catch (NumberFormatException ex) {
                continue;
            }

            if (!Double.isFinite(value)) {
                continue;
            }

            values.add(
                    new PrometheusMetricResponse.MetricValue(
                            metric.path("__name__")
                                    .asString(type.name()),

                            metric.path("instance")
                                    .asString("all"),

                            metric.path("pool")
                                    .asString(""),

                            value
                    )
            );
        }

        return new PrometheusMetricResponse(
                type.name(),
                getUnit(type),
                evaluatedAt,
                values,
                !values.isEmpty(),
                results.size() > MAX_RESULTS
        );
    }

    // 3. Build predefined PromQL queries
    private String buildQuery(
            PrometheusMetricType type,
            String job) {

        String selector = "job=\"" + job + "\"";

        return switch (type) {

            case CPU_USAGE ->
                    "max_over_time(process_cpu_usage{"
                            + selector + "}[5m]) * 100";

            case MEMORY_USAGE ->
                    "sum by (instance) "
                            + "(jvm_memory_used_bytes{"
                            + selector
                            + ",area=\"heap\"}) / 1048576";

            case HTTP_ERROR_RATE ->
                    "100 * (sum(rate("
                            + "http_server_requests_seconds_count{"
                            + selector
                            + ",status=~\"5..\"}[5m])) "
                            + "or vector(0)) / "
                            + "sum(rate("
                            + "http_server_requests_seconds_count{"
                            + selector + "}[5m]))";

            case RESPONSE_LATENCY ->
                    "1000 * sum(rate("
                            + "http_server_requests_seconds_sum{"
                            + selector + "}[5m])) / "
                            + "sum(rate("
                            + "http_server_requests_seconds_count{"
                            + selector + "}[5m]))";

            case DATABASE_CONNECTION_POOL ->
                    "{"
                            + selector
                            + ",__name__=~"
                            + "\"hikaricp_connections_"
                            + "(active|idle|pending|max|min)\"}";
        };
    }

    // 4. Metric measurement units
    private String getUnit(PrometheusMetricType type) {

        return switch (type) {

            case CPU_USAGE, HTTP_ERROR_RATE -> "percent";

            case MEMORY_USAGE -> "MiB";

            case RESPONSE_LATENCY -> "milliseconds";

            case DATABASE_CONNECTION_POOL -> "connections";
        };
    }

    // 5. Execute Prometheus HTTP request
    private JsonNode executeQuery(
            String query,
            Instant evaluatedAt,
            String token) {

        URI uri = UriComponentsBuilder
                .fromUriString(allowedBaseUrl)
                .pathSegment("api", "v1", "query")
                .queryParam("query", "{query}")
                .queryParam("time", "{time}")
                .queryParam("timeout", "8s")
                .queryParam("limit", MAX_RESULTS + 1)
                .encode()
                .buildAndExpand(
                        query,
                        evaluatedAt.toString()
                )
                .toUri();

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
                            "Prometheus response exceeds size limit"
                    );
                }

                JsonNode root = jsonMapper.readTree(bytes);

                if (root == null ||
                        !"success".equals(
                                root.path("status").asString("")
                        )) {

                    throw invalidResponse();
                }

                JsonNode results = root.path("data")
                        .path("result");

                if (!results.isArray()) {
                    throw invalidResponse();
                }

                return results;
            }

        } catch (JacksonException ex) {

            throw invalidResponse();

        } catch (IOException ex) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Unable to connect to Prometheus"
            );

        } catch (InterruptedException ex) {

            Thread.currentThread().interrupt();

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Prometheus request interrupted"
            );
        }
    }

    // 6. Validate server and job
    private void validateInputs(
            String baseUrl,
            String job) {

        if (baseUrl == null ||
                !allowedBaseUrl.equals(
                        baseUrl.trim().replaceAll("/+$", "")
                )) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Prometheus URL is not allowed"
            );
        }

        if (job == null ||
                !job.matches("[A-Za-z0-9_.:-]{1,150}")) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid Prometheus job"
            );
        }
    }

    // 7. Validate HTTP response
    private void validateResponseStatus(int status) {

        switch (status) {

            case 200 -> {
                return;
            }

            case 401, 403 -> throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Prometheus authentication failed"
            );

            case 429 -> throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Prometheus rate limit exceeded"
            );

            default -> throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Prometheus query failed"
            );
        }
    }

    private ResponseStatusException invalidResponse() {

        return new ResponseStatusException(
                HttpStatus.BAD_GATEWAY,
                "Invalid Prometheus response"
        );
    }
}