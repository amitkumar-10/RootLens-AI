package com.rootlens.backend.project.entity;

import com.rootlens.backend.authentication.entity.User;
import com.rootlens.backend.project.enums.ProjectEnvironment;
import com.rootlens.backend.project.enums.ProjectStatus;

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
        name = "projects",
        indexes = {
                @Index(
                        name = "idx_project_owner",
                        columnList = "owner_id"
                )
        },
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_project_owner_name_environment",
                        columnNames = {
                                "owner_id",
                                "name",
                                "environment"
                        }
                )
        }
)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Project {

    // Project ID
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    // Project name
    @Column(nullable = false, length = 100)
    private String name;

    // Project description
    @Column(length = 1000)
    private String description;

    // Application URL
    @Column(name = "application_url", length = 2048)
    private String applicationUrl;

    // Project environment
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ProjectEnvironment environment;

    // Project status
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ProjectStatus status = ProjectStatus.ACTIVE;

    // Project owner
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false)
    private User owner;

    // Hashed webhook secret
    @Column(name = "webhook_secret_hash")
    private String webhookSecretHash;

    // Webhook secret last updated
    @Column(name = "webhook_secret_updated_at")
    private Instant webhookSecretUpdatedAt;

    // Creation timestamp
    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    // Update timestamp
    @UpdateTimestamp
    @Column(nullable = false)
    private Instant updatedAt;

    // Constructor
    public Project(
            String name,
            String description,
            String applicationUrl,
            ProjectEnvironment environment,
            User owner) {

        this.name = name;
        this.description = description;
        this.applicationUrl = applicationUrl;
        this.environment = environment;
        this.owner = owner;
    }

    // Update project details
    public void updateProject(
            String name,
            String description,
            String applicationUrl,
            ProjectEnvironment environment) {

        this.name = name;
        this.description = description;
        this.applicationUrl = applicationUrl;
        this.environment = environment;
    }

    // Activate project
    public void activate() {
        this.status = ProjectStatus.ACTIVE;
    }

    // Deactivate project
    public void deactivate() {
        this.status = ProjectStatus.INACTIVE;
    }

    // Archive project
    public void archive() {
        this.status = ProjectStatus.ARCHIVED;
    }

    // Generate or rotate webhook secret
    public void updateWebhookSecret(String secretHash) {
        this.webhookSecretHash = secretHash;
        this.webhookSecretUpdatedAt = Instant.now();
    }

    // Revoke webhook secret
    public void revokeWebhookSecret() {
        this.webhookSecretHash = null;
        this.webhookSecretUpdatedAt = Instant.now();
    }

    // Check webhook configuration
    public boolean isWebhookConfigured() {
        return webhookSecretHash != null;
    }
}