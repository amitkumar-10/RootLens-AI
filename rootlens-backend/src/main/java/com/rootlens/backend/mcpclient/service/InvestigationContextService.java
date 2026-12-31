package com.rootlens.backend.mcpclient.service;

import com.rootlens.backend.investigation.queue.InvestigationJob;
import com.rootlens.backend.investigation.service.InvestigationAccessService;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;

import java.util.Map;

@Service
@RequiredArgsConstructor
public class InvestigationContextService {

    private final InvestigationAccessService investigationAccessService;

    // Create context for an authorized investigation
    public Map<String, Object> createContext(
            InvestigationJob job) {

        if (job == null ||
                job.projectId() == null ||
                job.incidentId() == null ||
                job.claimId() == null) {

            throw new IllegalArgumentException(
                    "Invalid investigation job"
            );
        }

        // Verify active investigation claim
        investigationAccessService.validateInvestigationAccess(
                job.projectId(),
                job.incidentId(),
                job.claimId()
        );

        // Create immutable investigation context
        return Map.of(
                "projectId", job.projectId().toString(),
                "incidentId", job.incidentId().toString(),
                "claimId", job.claimId().toString()
        );
    }
}