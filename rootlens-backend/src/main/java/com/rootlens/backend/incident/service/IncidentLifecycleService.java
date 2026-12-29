package com.rootlens.backend.incident.service;

import com.rootlens.backend.incident.entity.Incident;
import com.rootlens.backend.incident.enums.IncidentStatus;
import com.rootlens.backend.incident.enums.InvestigationStatus;
import com.rootlens.backend.incident.repository.IncidentRepository;
import com.rootlens.backend.project.service.ProjectAccessService;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class IncidentLifecycleService {

    private final IncidentRepository incidentRepository;
    private final ProjectAccessService projectAccessService;

    // 1. Acknowledge incident
    @Transactional
    public void acknowledgeIncident(
            UUID projectId,
            UUID incidentId,
            UUID userId) {

        projectAccessService.getEditableProject(projectId, userId);

        Incident incident = getIncident(projectId, incidentId);

        if (incident.getStatus() != IncidentStatus.OPEN) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Only open incidents can be acknowledged"
            );
        }

        incident.acknowledge();

        incidentRepository.save(incident);
    }

    // 2. Resolve incident
    @Transactional
    public void resolveIncident(
            UUID projectId,
            UUID incidentId,
            UUID userId) {

        projectAccessService.getEditableProject(projectId, userId);

        Incident incident = getIncident(projectId, incidentId);

        if (incident.getStatus() != IncidentStatus.OPEN &&
                incident.getStatus() != IncidentStatus.ACKNOWLEDGED) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Incident is already resolved or closed"
            );
        }

        if (incident.getInvestigationStatus()
                == InvestigationStatus.PENDING) {

            incident.skipInvestigation();
        }

        incident.resolve();

        incidentRepository.save(incident);
    }

    // 3. Close incident
    @Transactional
    public void closeIncident(
            UUID projectId,
            UUID incidentId,
            UUID userId) {

        projectAccessService.getEditableProject(projectId, userId);

        Incident incident = getIncident(projectId, incidentId);

        if (incident.getStatus() != IncidentStatus.RESOLVED) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Only resolved incidents can be closed"
            );
        }

        incident.close();

        incidentRepository.save(incident);
    }

    // 4. Retry failed investigation
    @Transactional
    public void retryInvestigation(
            UUID projectId,
            UUID incidentId,
            UUID userId) {

        projectAccessService.getActiveProject(projectId, userId);

        Incident incident = getIncident(projectId, incidentId);

        if (incident.getStatus() != IncidentStatus.OPEN &&
                incident.getStatus() != IncidentStatus.ACKNOWLEDGED) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Resolved or closed incidents cannot be retried"
            );
        }

        if (incident.getRecoveredAt() != null) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Recovered incidents cannot be retried"
            );
        }

        if (incident.getInvestigationStatus()
                != InvestigationStatus.FAILED) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Only failed investigations can be retried"
            );
        }

        incident.retryInvestigation();

        incidentRepository.save(incident);
    }

    // 5. Fetch and lock incident
    private Incident getIncident(
            UUID projectId,
            UUID incidentId) {

        return incidentRepository
                .findByIdForUpdate(incidentId)
                .filter(incident ->
                        incident.getProject().getId().equals(projectId)
                )
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Incident not found"
                        )
                );
    }
}