package com.rootlens.backend.investigation.service;

import com.rootlens.backend.integration.entity.Integration;
import com.rootlens.backend.integration.enums.IntegrationType;
import com.rootlens.backend.integration.repository.IntegrationRepository;
import com.rootlens.backend.security.EncryptionService;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class InvestigationIntegrationService {

    private final IntegrationRepository integrationRepository;
    private final InvestigationAccessService investigationAccessService;
    private final EncryptionService encryptionService;

    // 1. Get authorized integration
    public Integration getIntegration(
            UUID projectId,
            UUID incidentId,
            UUID claimId,
            IntegrationType type) {

        UUID authorizedProjectId =
                investigationAccessService.validateInvestigationAccess(
                        projectId,
                        incidentId,
                        claimId
                );

        Integration integration = integrationRepository
                .findByProject_IdAndType(
                        authorizedProjectId,
                        type
                )
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Integration is not configured"
                        )
                );

        if (!integration.isConnected()) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Integration is not connected"
            );
        }

        return integration;
    }

    // 2. Get integration with credentials
    public Integration getAuthenticatedIntegration(
            UUID projectId,
            UUID incidentId,
            UUID claimId,
            IntegrationType type) {

        Integration integration = getIntegration(
                projectId,
                incidentId,
                claimId,
                type
        );

        if (!integration.hasCredentials()) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Integration credentials are missing"
            );
        }

        return integration;
    }

    // 3. Decrypt credentials for internal backend use
    public String decryptCredentials(
            UUID projectId,
            UUID incidentId,
            UUID claimId,
            IntegrationType type) {

        Integration integration =
                getAuthenticatedIntegration(
                        projectId,
                        incidentId,
                        claimId,
                        type
                );

        try {

            return encryptionService.decrypt(
                    integration.readEncryptedCredentials(),
                    projectId,
                    type
            );

        } catch (IllegalStateException |
                 IllegalArgumentException ex) {

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to decrypt integration credentials"
            );
        }
    }
}