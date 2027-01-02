package com.rootlens.backend.report.service;

import com.rootlens.backend.agent.dto.AiInvestigationReport;

import com.rootlens.backend.incident.entity.Incident;
import com.rootlens.backend.incident.enums.InvestigationStatus;
import com.rootlens.backend.incident.repository.IncidentRepository;

import com.rootlens.backend.project.service.ProjectAccessService;

import com.rootlens.backend.report.dto.InvestigationReportResponse;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class InvestigationReportService {

    private final IncidentRepository incidentRepository;

    private final ProjectAccessService projectAccessService;

    private final JsonMapper jsonMapper;

    // ==========================================
    // 1. Retrieve investigation report
    // ==========================================

    @Transactional(readOnly = true)
    public InvestigationReportResponse getReport(

            UUID projectId,

            UUID incidentId,

            UUID userId) {

        // Verify project ownership
        projectAccessService.getOwnedProject(
                projectId,
                userId
        );

        // Retrieve project-specific incident
        Incident incident = incidentRepository
                .findByIdAndProject_Id(
                        incidentId,
                        projectId
                )
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Incident not found"
                        )
                );

        // Validate report availability
        validateReportAvailability(incident);

        // Convert stored JSON into Java object
        AiInvestigationReport report =
                deserializeReport(incident);

        // Calculate execution duration
        long executionTimeMs =
                calculateExecutionTime(incident);

        return new InvestigationReportResponse(

                incident.getId(),

                projectId,

                incident.getTitle(),

                incident.getDescription(),

                incident.getServiceName(),

                incident.getSource(),

                incident.getSeverity(),

                incident.getStatus(),

                incident.getInvestigationStatus(),

                incident.getStartedAt(),

                incident.getInvestigationStartedAt(),

                incident.getInvestigationCompletedAt(),

                executionTimeMs,

                incident.getInvestigationRetryCount(),

                report
        );
    }

    // ==========================================
    // 2. Validate report availability
    // ==========================================

    private void validateReportAvailability(
            Incident incident) {

        InvestigationStatus status =
                incident.getInvestigationStatus();

        if (status == InvestigationStatus.PENDING) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Investigation is pending"
            );
        }

        if (status == InvestigationStatus.IN_PROGRESS) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Investigation is currently running"
            );
        }

        if (status == InvestigationStatus.FAILED) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Investigation failed. Report unavailable"
            );
        }

        if (status == InvestigationStatus.SKIPPED) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Investigation was skipped"
            );
        }

        if (status != InvestigationStatus.COMPLETED
                || !incident.hasInvestigationReport()) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Investigation report not found"
            );
        }
    }

    // ==========================================
    // 3. Deserialize investigation report
    // ==========================================

    private AiInvestigationReport deserializeReport(
            Incident incident) {

        try {

            AiInvestigationReport report =
                    jsonMapper.readValue(

                            incident.readInvestigationReport(),

                            AiInvestigationReport.class
                    );

            if (report == null) {

                throw new ResponseStatusException(
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        "Stored investigation report is empty"
                );
            }

            return report;

        } catch (JacksonException ex) {

            log.error(
                    "Unable to deserialize report for incident: {}",
                    incident.getId()
            );

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to read investigation report"
            );
        }
    }

    // ==========================================
    // 4. Calculate investigation execution time
    // ==========================================

    private long calculateExecutionTime(
            Incident incident) {

        if (incident.getInvestigationStartedAt() == null
                || incident.getInvestigationCompletedAt() == null) {

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Investigation timestamps are missing"
            );
        }

        return Duration.between(

                incident.getInvestigationStartedAt(),

                incident.getInvestigationCompletedAt()

        ).toMillis();
    }
}