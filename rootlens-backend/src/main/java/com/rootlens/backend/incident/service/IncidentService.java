package com.rootlens.backend.incident.service;

import com.rootlens.backend.incident.dto.IncidentPageResponse;
import com.rootlens.backend.incident.dto.IncidentResponse;
import com.rootlens.backend.incident.entity.Incident;
import com.rootlens.backend.incident.enums.IncidentSeverity;
import com.rootlens.backend.incident.enums.IncidentStatus;
import com.rootlens.backend.incident.enums.InvestigationStatus;
import com.rootlens.backend.incident.repository.IncidentRepository;
import com.rootlens.backend.project.service.ProjectAccessService;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class IncidentService {

    private final IncidentRepository incidentRepository;
    private final ProjectAccessService projectAccessService;

    // 1. Get incident history with filters
    public IncidentPageResponse getAllIncidents(
            UUID projectId,
            UUID userId,
            IncidentStatus status,
            IncidentSeverity severity,
            InvestigationStatus investigationStatus,
            int page,
            int size) {

        // Verify project ownership
        projectAccessService.getOwnedProject(projectId, userId);

        // Validate pagination
        if (page < 0 || size < 1 || size > 100) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Page must be positive or zero and size must be between 1 and 100"
            );
        }

        Pageable pageable = PageRequest.of(page, size);

        Page<Incident> incidents =
                incidentRepository.filterIncidents(
                        projectId,
                        status,
                        severity,
                        investigationStatus,
                        pageable
                );

        return new IncidentPageResponse(
                incidents.getContent()
                        .stream()
                        .map(this::mapToResponse)
                        .toList(),

                incidents.getNumber(),
                incidents.getSize(),
                incidents.getTotalElements(),
                incidents.getTotalPages(),
                incidents.isLast()
        );
    }

    // 2. Get incident by ID
    public IncidentResponse getIncidentById(
            UUID projectId,
            UUID incidentId,
            UUID userId) {

        projectAccessService.getOwnedProject(projectId, userId);

        Incident incident = incidentRepository
                .findByIdAndProject_Id(incidentId, projectId)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Incident not found"
                        )
                );

        return mapToResponse(incident);
    }

    // 3. Convert entity into response DTO
    private IncidentResponse mapToResponse(Incident incident) {

        return new IncidentResponse(
                incident.getId(),
                incident.getProject().getId(),

                incident.getTitle(),
                incident.getDescription(),
                incident.getServiceName(),

                incident.getSource(),
                incident.getSeverity(),
                incident.getStatus(),
                incident.getInvestigationStatus(),

                incident.getInvestigationError(),

                incident.getGeneratorUrl(),
                incident.getDashboardUrl(),

                incident.getNotificationCount(),

                incident.getStartedAt(),
                incident.getLastReceivedAt(),
                incident.getRecoveredAt(),
                incident.getResolvedAt(),

                incident.getInvestigationStartedAt(),
                incident.getInvestigationCompletedAt(),

                incident.getCreatedAt(),
                incident.getUpdatedAt()
        );
    }
}