package com.rootlens.backend.agent.validation;

import com.rootlens.backend.agent.dto.AiInvestigationReport;
import com.rootlens.backend.agent.dto.InvestigationEvidence;

import com.rootlens.backend.agent.enums.ConfidenceLevel;
import com.rootlens.backend.agent.enums.EvidenceSource;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class InvestigationReportValidator {

    private final Validator validator;

    private static final Map<EvidenceSource, Set<String>>
            ALLOWED_EVIDENCE = Map.of(

            EvidenceSource.GITHUB,
            Set.of(
                    "getRecentCommits",
                    "getCommitDetails",
                    "getChangedFiles"
            ),

            EvidenceSource.JENKINS,
            Set.of(
                    "getRecentBuilds",
                    "getBuildDetails",
                    "getBuildLogs"
            ),

            EvidenceSource.PROMETHEUS,
            Set.of(
                    "getCpuUsage",
                    "getMemoryUsage",
                    "getHttpErrorRate",
                    "getResponseLatency",
                    "getDatabaseConnectionPoolMetrics"
            ),

            EvidenceSource.LOKI,
            Set.of(
                    "getApplicationLogs",
                    "getExceptionLogs",
                    "getErrorFrequency"
            ),

            EvidenceSource.GRAFANA,
            Set.of("grafanaAlert")
    );

    public void validate(AiInvestigationReport report) {

        // 1. Check empty response
        if (report == null) {

            throw new IllegalStateException(
                    "AI investigation report is empty"
            );
        }

        // 2. Validate DTO constraints
        Set<ConstraintViolation<AiInvestigationReport>>
                violations = validator.validate(report);

        if (!violations.isEmpty()) {

            String invalidFields = violations.stream()
                    .map(violation ->
                            violation.getPropertyPath().toString()
                    )
                    .distinct()
                    .sorted()
                    .toList()
                    .toString();

            throw new IllegalStateException(
                    "Invalid AI report fields: " + invalidFields
            );
        }

        // 3. Validate evidence sources
        for (InvestigationEvidence evidence : report.evidence()) {

            Set<String> allowedTools =
                    ALLOWED_EVIDENCE.get(evidence.source());

            if (allowedTools == null ||
                    !allowedTools.contains(evidence.toolName())) {

                throw new IllegalStateException(
                        "Invalid AI evidence source or tool"
                );
            }
        }

        // 4. Prevent unsupported confidence levels
        if (report.evidence().isEmpty() &&
                report.confidence() != ConfidenceLevel.LOW) {

            throw new IllegalStateException(
                    "Reports without evidence require LOW confidence"
            );
        }

        // 5. Check independent sources for high confidence
        long sourceCount = report.evidence()
                .stream()
                .map(InvestigationEvidence::source)
                .distinct()
                .count();

        if (report.confidence() == ConfidenceLevel.HIGH &&
                sourceCount < 2) {

            throw new IllegalStateException(
                    "HIGH confidence requires multiple evidence sources"
            );
        }

        // 6. Require missing evidence explanation
        if (report.evidence().isEmpty() &&
                report.missingEvidence().isEmpty()) {

            throw new IllegalStateException(
                    "Missing evidence explanation is required"
            );
        }
    }
}