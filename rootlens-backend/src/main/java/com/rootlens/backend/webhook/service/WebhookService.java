package com.rootlens.backend.webhook.service;

import com.rootlens.backend.incident.entity.Incident;
import com.rootlens.backend.incident.enums.AlertSource;
import com.rootlens.backend.incident.enums.IncidentSeverity;
import com.rootlens.backend.incident.enums.InvestigationStatus;
import com.rootlens.backend.incident.repository.IncidentRepository;

import com.rootlens.backend.project.entity.Project;
import com.rootlens.backend.project.enums.ProjectStatus;
import com.rootlens.backend.project.repository.ProjectRepository;

import com.rootlens.backend.webhook.dto.GrafanaAlert;
import com.rootlens.backend.webhook.dto.GrafanaWebhookRequest;
import com.rootlens.backend.webhook.dto.WebhookResponse;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class WebhookService {

    private final IncidentRepository incidentRepository;
    private final ProjectRepository projectRepository;
    private final JsonMapper jsonMapper;

    // 1. Process incoming Grafana webhook
    @Transactional
    public WebhookResponse processWebhook(
            UUID projectId,
            GrafanaWebhookRequest request) {

        Project project = projectRepository
                .findForWebhookProcessing(projectId)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Project not found"
                        )
                );

        // Verify project is still active
        if (project.getStatus() != ProjectStatus.ACTIVE
                || !project.getOwner().isEnabled()
                || !project.isWebhookConfigured()) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Project is unavailable"
            );
        }

        log.info(
                "Processing Grafana webhook. Project: {}, Alerts: {}",
                projectId,
                request.alerts().size()
        );

        // Process every individual alert
        for (GrafanaAlert alert : request.alerts()) {

            processAlert(project, alert);
        }

        return new WebhookResponse(
                projectId,
                "Webhook processed successfully",
                request.alerts().size(),
                Instant.now()
        );
    }

    // 2. Process individual Grafana alert
    private void processAlert(
            Project project,
            GrafanaAlert alert) {

        Instant startedAt = alert.startsAt()
                .truncatedTo(ChronoUnit.MICROS);

        // Validate recovery timestamp
        if (alert.isResolved()
                && (alert.recoveryTime() == null
                || alert.recoveryTime().isBefore(alert.startsAt()))) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid alert recovery timestamp"
            );
        }

        // Check whether this incident already exists
        Optional<Incident> existingIncident =
                incidentRepository
                        .findByProject_IdAndSourceAndFingerprintAndStartedAt(
                                project.getId(),
                                AlertSource.GRAFANA,
                                alert.fingerprint(),
                                startedAt
                        );

        if (existingIncident.isPresent()) {

            updateExistingIncident(
                    existingIncident.get(),
                    alert
            );

        } else {

            createIncident(
                    project,
                    alert,
                    startedAt
            );
        }
    }

    // 3. Create new incident
    private void createIncident(
            Project project,
            GrafanaAlert alert,
            Instant startedAt) {

        Incident incident = new Incident(
                project,
                limitLength(alert.alertName(), 255),
                alert.description(),
                AlertSource.GRAFANA,
                mapSeverity(alert.severity()),
                alert.fingerprint(),
                limitLength(alert.applicationName(), 255),
                convertToJson(alert.labels()),
                convertToJson(alert.annotations()),
                alert.generatorUrl(),
                alert.dashboardUrl(),
                startedAt
        );

        // Handle recovery received before firing notification
        if (alert.isResolved()) {

            incident.markRecovered(
                    alert.recoveryTime()
            );

            incident.skipInvestigation();
        }

        Incident savedIncident =
                incidentRepository.save(incident);

        log.info(
                "New incident created. Incident: {}, Project: {}",
                savedIncident.getId(),
                project.getId()
        );
    }

    // 4. Update existing incident
    private void updateExistingIncident(
            Incident incident,
            GrafanaAlert alert) {

        // Increment notification count
        incident.recordNotification();

        // Record recovery only once
        if (alert.isResolved()
                && incident.getRecoveredAt() == null) {

            incident.markRecovered(
                    alert.recoveryTime()
            );

            // Skip investigation if it has not started
            if (incident.getInvestigationStatus()
                    == InvestigationStatus.PENDING) {

                incident.skipInvestigation();
            }

            log.info(
                    "Incident recovery recorded. Incident: {}",
                    incident.getId()
            );
        }

        incidentRepository.save(incident);

        log.info(
                "Incident updated. Incident: {}, Notifications: {}",
                incident.getId(),
                incident.getNotificationCount()
        );
    }

    // 5. Convert Grafana severity into internal enum
    private IncidentSeverity mapSeverity(String severity) {

        if (severity == null || severity.isBlank()) {

            return IncidentSeverity.UNKNOWN;
        }

        return switch (severity.trim()
                .toLowerCase(Locale.ROOT)) {

            case "critical", "fatal" ->
                    IncidentSeverity.CRITICAL;

            case "high", "error" ->
                    IncidentSeverity.HIGH;

            case "warning", "warn" ->
                    IncidentSeverity.WARNING;

            case "info", "information" ->
                    IncidentSeverity.INFO;

            default ->
                    IncidentSeverity.UNKNOWN;
        };
    }

    // 6. Convert labels and annotations into JSON
    private String convertToJson(
            Map<String, String> data) {

        if (data == null || data.isEmpty()) {

            return "{}";
        }

        return jsonMapper.writeValueAsString(data);
    }

    // 7. Prevent oversized database field values
    private String limitLength(
            String value,
            int maxLength) {

        if (value == null) {
            return null;
        }

        if (value.codePointCount(0, value.length()) <= maxLength) {
            return value;
        }

        return value.substring(
                0,
                value.offsetByCodePoints(0, maxLength)
        );
    }
}