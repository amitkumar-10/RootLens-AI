package com.rootlens.backend.report.service;

import com.rootlens.backend.agent.enums.ConfidenceLevel;
import com.rootlens.backend.incident.enums.IncidentSeverity;

import com.rootlens.backend.project.service.ProjectAccessService;

import com.rootlens.backend.report.dto.ReportHistoryResponse;
import com.rootlens.backend.report.repository.ReportHistoryRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ReportHistoryService {

    private final ReportHistoryRepository reportHistoryRepository;

    private final ProjectAccessService projectAccessService;

    // Retrieve project investigation history
    @Transactional(readOnly = true)
    public ReportHistoryResponse getReportHistory(

            UUID projectId,

            UUID userId,

            IncidentSeverity severity,

            ConfidenceLevel confidence,

            String search,

            int page,

            int size) {

        // Verify project ownership
        projectAccessService.getOwnedProject(
                projectId,
                userId
        );

        // Validate pagination
        if (page < 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Page number cannot be negative"
            );
        }

        if (size < 1 || size > 100) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Page size must be between 1 and 100"
            );
        }

        // Validate search query
        if (search != null && search.length() > 255) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Search query cannot exceed 255 characters"
            );
        }

        String normalizedSearch =
                search == null || search.isBlank()
                        ? null
                        : search.strip();

        return reportHistoryRepository.findReports(

                projectId,

                severity,

                confidence,

                normalizedSearch,

                page,

                size
        );
    }
}