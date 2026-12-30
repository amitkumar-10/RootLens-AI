package com.rootlens.backend.investigation.service;

import com.rootlens.backend.incident.enums.InvestigationStatus;
import com.rootlens.backend.incident.repository.IncidentRepository;
import com.rootlens.backend.project.enums.ProjectStatus;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class InvestigationAccessService {

    private final IncidentRepository incidentRepository;

    @Transactional(readOnly = true)
    public UUID validateInvestigationAccess(
            UUID projectId,
            UUID incidentId,
            UUID claimId) {

        if (projectId == null ||
                incidentId == null ||
                claimId == null) {

            throw accessDenied();
        }

        return incidentRepository
                .findAuthorizedInvestigationProject(
                        incidentId,
                        projectId,
                        claimId,
                        InvestigationStatus.IN_PROGRESS,
                        ProjectStatus.ACTIVE
                )
                .orElseThrow(this::accessDenied);
    }

    private ResponseStatusException accessDenied() {

        return new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "Invalid or inactive investigation"
        );
    }
}