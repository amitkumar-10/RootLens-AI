package com.rootlens.backend.integration.client;

import com.rootlens.backend.integration.enums.IntegrationType;

import lombok.RequiredArgsConstructor;

import org.springframework.beans.factory.annotation.Value;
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
import java.util.Map;

@Component
@RequiredArgsConstructor
public class MonitoringClient {

    private final JsonMapper jsonMapper;

    @Value("${app.prometheus.base-url}")
    private String prometheusUrl;

    @Value("${app.loki.base-url}")
    private String lokiUrl;

    @Value("${app.grafana.base-url}")
    private String grafanaUrl;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    public void verify(
            IntegrationType type,
            String baseUrl,
            String accessToken,
            Map<String, String> configuration) {

        String allowedUrl = switch (type) {

            case PROMETHEUS -> prometheusUrl;
            case LOKI -> lokiUrl;
            case GRAFANA -> grafanaUrl;

            default -> throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Unsupported monitoring integration"
            );
        };

        allowedUrl = allowedUrl.replaceAll("/+$", "");

        // Verify configured destination before sending credentials
        if (!allowedUrl.equals(baseUrl.replaceAll("/+$", ""))) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Monitoring server URL is not allowed"
            );
        }

        URI uri = buildVerificationUri(
                type,
                allowedUrl,
                configuration
        );

        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(uri)
                .timeout(Duration.ofSeconds(10))
                .header("Accept", "application/json")
                .GET();

        if (accessToken != null && !accessToken.isBlank()) {

            builder.header(
                    "Authorization",
                    "Bearer " + accessToken
            );
        }

        try {

            HttpResponse<String> response = httpClient.send(
                    builder.build(),
                    HttpResponse.BodyHandlers.ofString()
            );

            if (response.statusCode() == 401
                    || response.statusCode() == 403) {

                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Invalid credentials or insufficient permissions"
                );
            }

            if (response.statusCode() != 200) {

                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        type + " verification failed"
                );
            }

            JsonNode root = jsonMapper.readTree(response.body());

            validateResponse(type, root, configuration);

        } catch (IOException ex) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Unable to connect to " + type
            );

        } catch (InterruptedException ex) {

            Thread.currentThread().interrupt();

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Connection verification interrupted"
            );

        } catch (tools.jackson.core.JacksonException ex) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Invalid monitoring service response"
            );
        }
    }

    private URI buildVerificationUri(
            IntegrationType type,
            String baseUrl,
            Map<String, String> configuration) {

        return switch (type) {

            case PROMETHEUS -> URI.create(
                    baseUrl + "/api/v1/label/job/values"
            );

            case LOKI -> URI.create(
                    baseUrl + "/loki/api/v1/label/application/values"
            );

            case GRAFANA -> {

                String uid = configuration.get("dashboardUid");

                if (uid == null || !uid.matches("[A-Za-z0-9_-]+")) {

                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "Invalid dashboard UID"
                    );
                }

                yield UriComponentsBuilder
                        .fromUriString(baseUrl)
                        .pathSegment(
                                "apis",
                                "dashboard.grafana.app",
                                "v1",
                                "namespaces",
                                "default",
                                "dashboards",
                                uid
                        )
                        .build()
                        .encode()
                        .toUri();
            }

            default -> throw new IllegalArgumentException(
                    "Unsupported integration type"
            );
        };
    }

    private void validateResponse(
            IntegrationType type,
            JsonNode root,
            Map<String, String> configuration) {

        if (root == null || !root.isObject()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Invalid monitoring response"
            );
        }

        if (type == IntegrationType.GRAFANA) {

            String uid = root.path("metadata")
                    .path("name")
                    .asString("");

            if (!uid.equals(configuration.get("dashboardUid"))) {

                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "Grafana dashboard not found"
                );
            }

            return;
        }

        if (!"success".equals(root.path("status").asString(""))) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Monitoring API returned an error"
            );
        }

        String expectedValue =
                type == IntegrationType.PROMETHEUS
                        ? configuration.get("job")
                        : configuration.get("application");

        for (JsonNode value : root.path("data")) {

            if (value.asString("").equals(expectedValue)) {
                return;
            }
        }

        throw new ResponseStatusException(
                HttpStatus.BAD_GATEWAY,
                "Configured monitoring label not found"
        );
    }
}