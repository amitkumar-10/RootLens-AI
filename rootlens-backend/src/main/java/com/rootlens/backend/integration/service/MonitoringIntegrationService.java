package com.rootlens.backend.integration.service;

import com.rootlens.backend.integration.dto.GrafanaIntegrationRequest;
import com.rootlens.backend.integration.dto.IntegrationResponse;
import com.rootlens.backend.integration.dto.LokiIntegrationRequest;
import com.rootlens.backend.integration.dto.PrometheusIntegrationRequest;
import com.rootlens.backend.integration.entity.Integration;
import com.rootlens.backend.integration.enums.IntegrationStatus;
import com.rootlens.backend.integration.enums.IntegrationType;
import com.rootlens.backend.integration.repository.IntegrationRepository;
import com.rootlens.backend.project.service.ProjectAccessService;
import com.rootlens.backend.security.EncryptionService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
public class MonitoringIntegrationService {
    private final IntegrationRepository repository;
    private final ProjectAccessService access;
    private final EncryptionService encryption;
    private final JsonMapper mapper;
    private final TransactionTemplate transactions;

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(4))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    @Value("${app.prometheus.base-url}") private String prometheusUrl;
    @Value("${app.loki.base-url}") private String lokiUrl;
    @Value("${app.grafana.base-url}") private String grafanaUrl;

    // One operator-approved project and selector per local monitoring source.
    @Value("${PROMETHEUS_PROJECT_ID:}") private String prometheusProject;
    @Value("${PROMETHEUS_JOB:}") private String prometheusJob;
    @Value("${LOKI_PROJECT_ID:}") private String lokiProject;
    @Value("${LOKI_APPLICATION:}") private String lokiApplication;

    public MonitoringIntegrationService(IntegrationRepository repository,
                                        ProjectAccessService access, EncryptionService encryption,
                                        JsonMapper mapper, TransactionTemplate transactions) {
        this.repository = repository;
        this.access = access;
        this.encryption = encryption;
        this.mapper = mapper;
        this.transactions = transactions;
    }

    public IntegrationResponse connectPrometheus(UUID projectId, UUID userId,
                                                 PrometheusIntegrationRequest request) {
        access.getEditableProject(projectId, userId);
        String job = allowedLabel(projectId, prometheusProject, request.job(), prometheusJob);
        String base = allowedBase(request.baseUrl(), prometheusUrl);
        return configure(projectId, userId, IntegrationType.PROMETHEUS, base,
                Map.of("job", job), request.accessToken());
    }

    public IntegrationResponse connectLoki(UUID projectId, UUID userId,
                                           LokiIntegrationRequest request) {
        access.getEditableProject(projectId, userId);
        String application = allowedLabel(projectId, lokiProject, request.application(), lokiApplication);
        String base = allowedBase(request.baseUrl(), lokiUrl);
        return configure(projectId, userId, IntegrationType.LOKI, base,
                Map.of("application", application), request.accessToken());
    }

    // Grafana dashboard verification is separate from Prometheus and Loki.
    public IntegrationResponse connectGrafana(UUID projectId, UUID userId,
                                              GrafanaIntegrationRequest request) {
        access.getEditableProject(projectId, userId);
        String base = allowedBase(request.baseUrl(), grafanaUrl);
        if (request.dashboardUid() == null || request.dashboardUid().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Dashboard UID is required");
        }
        return configure(projectId, userId, IntegrationType.GRAFANA, base,
                Map.of("dashboardUid", request.dashboardUid().strip()), request.accessToken());
    }

    private IntegrationResponse configure(UUID projectId, UUID userId, IntegrationType type,
                                          String base, Map<String, String> config, String suppliedToken) {
        Integration previous = repository.findByProject_IdAndType(projectId, type).orElse(null);
        if (previous != null && previous.getStatus() == IntegrationStatus.DISABLED) {
            throw conflict("Enable this integration before reconnecting");
        }
        String encrypted = previous == null ? null : previous.readEncryptedCredentials();
        String token = suppliedToken == null ? "" : suppliedToken.strip();
        if (!token.isBlank()) {
            if (token.chars().anyMatch(c -> c < 33 || c > 126)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid token format");
            }
            encrypted = encryption.encrypt(token, projectId, type);
        } else if (previous != null && previous.hasCredentials()) {
            if (!base.equals(normalize(previous.getBaseUrl()))) {
                throw conflict("Provide new credentials when changing the monitoring server");
            }
            if (type != IntegrationType.GRAFANA) {
                token = encryption.decrypt(encrypted, projectId, type);
            }
        }

        // Verify before saving. Failed checks leave the previous configuration intact.
        boolean verified = switch (type) {
            case PROMETHEUS -> {
                verifyPrometheus(base, config.get("job"), token);
                yield true;
            }
            case LOKI -> {
                verifyLoki(base, config.get("application"), token);
                yield true;
            }
            case GRAFANA -> false;
            default -> throw new IllegalArgumentException("Unsupported monitoring provider");
        };

        String credential = encrypted;
        String json = mapper.writeValueAsString(config);
        return Objects.requireNonNull(transactions.execute(tx -> {
            var project = access.getEditableProject(projectId, userId);
            Integration row;
            if (previous == null) {
                if (repository.existsByProject_IdAndType(projectId, type)) {
                    throw conflict("Integration changed. Reload and retry");
                }
                row = new Integration(project, type, base, json, credential);
            } else {
                row = repository.findForUpdate(previous.getId(), projectId)
                        .orElseThrow(() -> conflict("Integration removed during verification"));
                if (row.getStatus() == IntegrationStatus.DISABLED
                        || !Objects.equals(row.getUpdatedAt(), previous.getUpdatedAt())) {
                    throw conflict("Integration changed. Reload and retry");
                }
                row.updateConfiguration(base, json, credential);
            }
            if (verified) {
                row.markConnected();
            }
            Integration saved = repository.saveAndFlush(row);
            return new IntegrationResponse(saved.getId(), projectId, saved.getType(),
                    saved.getStatus(), saved.getBaseUrl(), config, saved.hasCredentials(),
                    saved.getLastVerifiedAt(), saved.getLastError(), saved.getCreatedAt(),
                    saved.getUpdatedAt());
        }));
    }

    private void verifyPrometheus(String base, String job, String token) {
        String query = "up{job=\"" + job + "\"} == 1";
        JsonNode result = readResult(base + "/api/v1/query?query=" + encode(query), token, "vector");
        for (int i = 0; i < result.size(); i++) {
            JsonNode series = result.path(i);
            if (job.equals(series.path("metric").path("job").asString(""))
                    && "1".equals(series.path("value").path(1).asString(""))) {
                return;
            }
        }
        throw conflict("No healthy Prometheus target for the configured job");
    }

    private void verifyLoki(String base, String application, String token) {
        String query = "{application=\"" + application + "\"}";
        JsonNode result = readResult(base + "/loki/api/v1/query_range?query=" + encode(query)
                + "&since=15m&direction=backward&limit=1", token, "streams");
        for (int i = 0; i < result.size(); i++) {
            JsonNode stream = result.path(i);
            if (application.equals(stream.path("stream").path("application").asString(""))
                    && !stream.path("values").path(0).path(1).asString("").isBlank()) {
                return;
            }
        }
        throw conflict("No matching Loki logs in the last 15 minutes");
    }

    private JsonNode readResult(String url, String token, String expectedType) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(10)).header("Accept", "application/json").GET();
        if (!token.isBlank()) {
            builder.header("Authorization", "Bearer " + token);
        }
        try {
            var response = http.send(builder.build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            int status = response.statusCode();
            if (status != 200) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "Monitoring provider returned HTTP " + status);
            }
            JsonNode root = mapper.readTree(response.body());
            JsonNode data = root.path("data");
            if (!"success".equals(root.path("status").asString(""))
                    || !expectedType.equals(data.path("resultType").asString(""))
                    || !data.path("result").isArray()) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "Unexpected monitoring response");
            }
            return data.path("result");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Monitoring verification interrupted");
        } catch (IOException | JacksonException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Cannot reach monitoring provider or parse its response");
        }
    }

    private static String allowedLabel(UUID projectId, String approvedProject,
                                       String requested, String approvedLabel) {
        String label = requested == null ? "" : requested.strip();
        if (!projectId.toString().equalsIgnoreCase(approvedProject.strip())
                || !label.equals(approvedLabel.strip()) || !label.matches("[A-Za-z0-9_.:-]{1,128}")) {
            throw conflict("Check the project ID and monitoring label configured in .env");
        }
        return label;
    }

    private static String allowedBase(String requested, String configured) {
        String base = normalize(configured);
        if (base.isBlank() || !base.equals(normalize(requested))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Monitoring service URL is not allowed");
        }
        return base;
    }

    private static String normalize(String value) {
        return value == null ? "" : value.strip().replaceAll("/+$", "");
    }

    private static String encode(String query) {
        return URLEncoder.encode(query, StandardCharsets.UTF_8);
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
