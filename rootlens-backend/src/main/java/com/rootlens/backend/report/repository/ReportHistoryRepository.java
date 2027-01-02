package com.rootlens.backend.report.repository;

import com.rootlens.backend.agent.enums.ConfidenceLevel;
import com.rootlens.backend.incident.enums.IncidentSeverity;
import com.rootlens.backend.incident.enums.IncidentStatus;

import com.rootlens.backend.report.dto.ReportHistoryItem;
import com.rootlens.backend.report.dto.ReportHistoryResponse;

import lombok.RequiredArgsConstructor;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class ReportHistoryRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    // Retrieve investigation report history
    public ReportHistoryResponse findReports(

            UUID projectId,

            IncidentSeverity severity,

            ConfidenceLevel confidence,

            String search,

            int page,

            int size) {

        MapSqlParameterSource params =
                new MapSqlParameterSource();

        params.addValue("projectId", projectId);

        // Common filtering conditions
        StringBuilder conditions = new StringBuilder("""
                FROM incidents i

                WHERE i.project_id = :projectId

                AND i.investigation_status = 'COMPLETED'

                AND i.investigation_report IS NOT NULL

                AND i.investigation_started_at IS NOT NULL

                AND i.investigation_completed_at IS NOT NULL
                """);

        // Filter by incident severity
        if (severity != null) {

            conditions.append("""
                    AND i.severity = :severity
                    """);

            params.addValue(
                    "severity",
                    severity.name()
            );
        }

        // Filter by investigation confidence
        if (confidence != null) {

            conditions.append("""
                    AND (
                        CAST(i.investigation_report AS jsonb)
                        ->> 'confidence'
                    ) = :confidence
                    """);

            params.addValue(
                    "confidence",
                    confidence.name()
            );
        }

        // Search by incident title
        if (search != null && !search.isBlank()) {

            conditions.append("""
                    AND POSITION(
                        LOWER(:search) IN LOWER(i.title)
                    ) > 0
                    """);

            params.addValue(
                    "search",
                    search.strip()
            );
        }

        // Count matching reports
        String countSql =
                "SELECT COUNT(*) " + conditions;

        Long count = jdbcTemplate.queryForObject(
                countSql,
                params,
                Long.class
        );

        long totalElements = count == null ? 0 : count;

        // Pagination
        params.addValue("limit", size);

        params.addValue(
                "offset",
                (long) page * size
        );

        // Retrieve report summary fields
        String sql = """
                SELECT

                    i.id AS incident_id,

                    i.project_id,

                    i.title,

                    i.service_name,

                    i.severity,

                    i.status AS incident_status,

                    i.started_at,

                    i.investigation_started_at,

                    i.investigation_completed_at,

                    i.investigation_retry_count,

                    CAST(i.investigation_report AS jsonb)
                        ->> 'confidence' AS confidence,

                    CAST(i.investigation_report AS jsonb)
                        ->> 'summary' AS summary,

                    CAST(i.investigation_report AS jsonb)
                        ->> 'probableRootCause' AS root_cause

                """ + conditions + """

                ORDER BY
                    i.investigation_completed_at DESC,
                    i.id DESC

                LIMIT :limit
                OFFSET :offset
                """;

        List<ReportHistoryItem> reports =
                jdbcTemplate.query(

                        sql,

                        params,

                        (rs, rowNum) -> {

                            Timestamp started =
                                    rs.getTimestamp(
                                            "investigation_started_at"
                                    );

                            Timestamp completed =
                                    rs.getTimestamp(
                                            "investigation_completed_at"
                                    );

                            Instant startedAt =
                                    started.toInstant();

                            Instant completedAt =
                                    completed.toInstant();

                            long executionTimeMs =
                                    Duration.between(
                                            startedAt,
                                            completedAt
                                    ).toMillis();

                            return new ReportHistoryItem(

                                    rs.getObject(
                                            "incident_id",
                                            UUID.class
                                    ),

                                    rs.getObject(
                                            "project_id",
                                            UUID.class
                                    ),

                                    rs.getString("title"),

                                    rs.getString("service_name"),

                                    IncidentSeverity.valueOf(
                                            rs.getString("severity")
                                    ),

                                    IncidentStatus.valueOf(
                                            rs.getString(
                                                    "incident_status"
                                            )
                                    ),

                                    ConfidenceLevel.valueOf(
                                            rs.getString("confidence")
                                    ),

                                    rs.getString("summary"),

                                    rs.getString("root_cause"),

                                    executionTimeMs,

                                    rs.getInt(
                                            "investigation_retry_count"
                                    ),

                                    rs.getTimestamp("started_at")
                                            .toInstant(),

                                    completedAt
                            );
                        }
                );

        int totalPages = (int) Math.ceil(
                (double) totalElements / size
        );

        boolean last = (long) page + 1 >= totalPages;

        return new ReportHistoryResponse(

                reports,

                page,

                size,

                totalElements,

                totalPages,

                last
        );
    }
}