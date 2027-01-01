package com.rootlens.backend.incident.entity;

import com.rootlens.backend.incident.enums.AlertSource;
import com.rootlens.backend.incident.enums.IncidentSeverity;
import com.rootlens.backend.incident.enums.IncidentStatus;
import com.rootlens.backend.incident.enums.InvestigationStatus;
import com.rootlens.backend.project.entity.Project;

import jakarta.persistence.*;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "incidents",
        indexes = {

                @Index(
                        name = "idx_incident_project_status",
                        columnList = "project_id, status"
                ),

                @Index(
                        name = "idx_incident_project_created",
                        columnList = "project_id, created_at"
                ),

                @Index(
                        name = "idx_incident_investigation_status",
                        columnList = "investigation_status"
                )
        },
        uniqueConstraints = {

                @UniqueConstraint(
                        name = "uk_incident_alert_occurrence",
                        columnNames = {
                                "project_id",
                                "source",
                                "fingerprint",
                                "started_at"
                        }
                )
        }
)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Incident {

    // Incident ID
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    // Associated project
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    // Incident title
    @Column(nullable = false, length = 255)
    private String title;

    // Incident description
    @Column(columnDefinition = "TEXT")
    private String description;

    // Alert source
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AlertSource source;

    // Incident severity
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private IncidentSeverity severity;

    // Incident lifecycle status
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private IncidentStatus status = IncidentStatus.OPEN;

    // AI investigation status
    @Enumerated(EnumType.STRING)
    @Column(name = "investigation_status", nullable = false)
    private InvestigationStatus investigationStatus =
            InvestigationStatus.PENDING;

    // Investigation start timestamp
    @Column(name = "investigation_started_at")
    private Instant investigationStartedAt;

    // Investigation completion timestamp
    @Column(name = "investigation_completed_at")
    private Instant investigationCompletedAt;

    // Investigation failure reason
    @Column(name = "investigation_error", length = 500)
    private String investigationError;

    // Unique investigation worker claim
    @Column(name = "investigation_claim_id")
    private UUID investigationClaimId;

    // Grafana alert fingerprint
    @Column(nullable = false, length = 255)
    private String fingerprint;

    // Affected application
    @Column(name = "service_name", length = 255)
    private String serviceName;

    // Alert labels stored as JSON
    @Column(columnDefinition = "TEXT")
    private String labels;

    // Alert annotations stored as JSON
    @Column(columnDefinition = "TEXT")
    private String annotations;

    // Grafana alert rule URL
    @Column(name = "generator_url", length = 2048)
    private String generatorUrl;

    // Grafana dashboard URL
    @Column(name = "dashboard_url", length = 2048)
    private String dashboardUrl;

    // Total notifications received
    @Column(name = "notification_count", nullable = false)
    private long notificationCount = 1;

    // Original alert start time
    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    // Latest notification timestamp
    @Column(name = "last_received_at", nullable = false)
    private Instant lastReceivedAt;

    // Automatic recovery timestamp
    @Column(name = "recovered_at")
    private Instant recoveredAt;

    // Developer-confirmed resolution timestamp
    @Column(name = "resolved_at")
    private Instant resolvedAt;

    // Record creation timestamp
    @CreationTimestamp
    @Column(
            name = "created_at",
            nullable = false,
            updatable = false
    )
    private Instant createdAt;

    // Record update timestamp
    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    // Optimistic locking
    @Version
    private Long version;

    // Store generated AI investigation report
    @Getter(AccessLevel.NONE)
    @Column(name = "investigation_report", columnDefinition = "TEXT")
    private String investigationReport;

    // Number of automatic retries scheduled
    @Column(name = "investigation_retry_count", nullable = false)
    private int investigationRetryCount = 0;

    // Next eligible retry timestamp
    @Column(name = "next_retry_at")
    private Instant nextRetryAt;

    // Constructor
    public Incident(
            Project project,
            String title,
            String description,
            AlertSource source,
            IncidentSeverity severity,
            String fingerprint,
            String serviceName,
            String labels,
            String annotations,
            String generatorUrl,
            String dashboardUrl,
            Instant startedAt) {

        this.project = project;
        this.title = title;
        this.description = description;
        this.source = source;
        this.severity = severity;
        this.fingerprint = fingerprint;
        this.serviceName = serviceName;
        this.labels = labels;
        this.annotations = annotations;
        this.generatorUrl = generatorUrl;
        this.dashboardUrl = dashboardUrl;
        this.startedAt = startedAt;
        this.lastReceivedAt = Instant.now();
    }

    // ==========================================
    // Incident lifecycle methods
    // ==========================================

    // Record repeated Grafana notifications
    public void recordNotification() {

        this.notificationCount++;
        this.lastReceivedAt = Instant.now();
    }

    // Acknowledge incident
    public void acknowledge() {

        this.status = IncidentStatus.ACKNOWLEDGED;
    }

    // Record automatic recovery
    public void markRecovered(Instant recoveredAt) {

        this.recoveredAt = recoveredAt;
    }

    // Resolve incident
    public void resolve() {

        this.status = IncidentStatus.RESOLVED;
        this.resolvedAt = Instant.now();
    }

    // Close incident
    public void close() {

        this.status = IncidentStatus.CLOSED;
    }

    // ==========================================
    // Investigation lifecycle methods
    // ==========================================

    // Start AI investigation
    public void startInvestigation() {

        this.investigationStatus =
                InvestigationStatus.IN_PROGRESS;

        this.investigationStartedAt = Instant.now();
        this.investigationCompletedAt = null;
        this.investigationError = null;
        this.investigationClaimId = UUID.randomUUID();
        this.nextRetryAt = null;
    }

    // Complete AI investigation
    public void completeInvestigation() {

        this.investigationStatus =
                InvestigationStatus.COMPLETED;

        this.investigationCompletedAt = Instant.now();
        this.investigationError = null;
        this.investigationClaimId = null;
        this.nextRetryAt = null;
    }

    // Mark investigation as failed
    public void failInvestigation(String error) {

        this.investigationStatus =
                InvestigationStatus.FAILED;

        this.investigationCompletedAt = Instant.now();
        this.investigationError = error;
        this.investigationClaimId = null;
        this.nextRetryAt = null;
    }

    // Skip AI investigation
    // Skip investigation and invalidate worker ownership
    public void skipInvestigation() {

        this.investigationStatus =
                InvestigationStatus.SKIPPED;

        this.investigationCompletedAt = Instant.now();

        this.investigationClaimId = null;

        this.nextRetryAt = null;

        this.investigationError = null;
    }

    public void retryInvestigation() {

        this.investigationStatus =
                InvestigationStatus.PENDING;

        this.investigationStartedAt = null;
        this.investigationCompletedAt = null;
        this.investigationError = null;
        this.investigationClaimId = null;
        this.investigationRetryCount = 0;
        this.nextRetryAt = null;
    }

    // Store investigation report
    public void saveInvestigationReport(String report) {

        if (report == null || report.isBlank()) {

            throw new IllegalArgumentException(
                    "Investigation report cannot be empty"
            );
        }

        this.investigationReport = report;
    }

    // Read investigation report internally
    public String readInvestigationReport() {

        return investigationReport;
    }

    public boolean hasInvestigationReport() {

        return investigationReport != null
                && !investigationReport.isBlank();
    }

    // Schedule an automatic retry
    public void scheduleRetry(
            String error,
            long delaySeconds) {

        if (investigationStatus
                != InvestigationStatus.IN_PROGRESS) {

            throw new IllegalStateException(
                    "Only active investigations can schedule retries"
            );
        }

        if (delaySeconds <= 0) {

            throw new IllegalArgumentException(
                    "Retry delay must be positive"
            );
        }

        this.investigationStatus =
                InvestigationStatus.FAILED;

        this.investigationError = error;

        this.investigationCompletedAt = Instant.now();

        this.investigationClaimId = null;

        this.investigationRetryCount++;

        this.nextRetryAt =
                Instant.now().plusSeconds(delaySeconds);
    }

}