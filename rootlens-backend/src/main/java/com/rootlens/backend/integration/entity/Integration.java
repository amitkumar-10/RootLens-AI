package com.rootlens.backend.integration.entity;

import com.rootlens.backend.integration.enums.IntegrationStatus;
import com.rootlens.backend.integration.enums.IntegrationType;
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
        name = "integrations",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_integration_project_type",
                        columnNames = {
                                "project_id",
                                "integration_type"
                        }
                )
        }
)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Integration {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    // Associated project
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    // Integration provider
    @Enumerated(EnumType.STRING)
    @Column(name = "integration_type", nullable = false)
    private IntegrationType type;

    // Connection status
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private IntegrationStatus status = IntegrationStatus.PENDING;

    // External service URL
    @Column(name = "base_url", nullable = false, length = 2048)
    private String baseUrl;

    // Non-sensitive provider-specific configuration
    @Column(name = "configuration", columnDefinition = "TEXT")
    private String configuration;

    // Encrypted credentials
    @Getter(AccessLevel.NONE)
    @Column(name = "encrypted_credentials", columnDefinition = "TEXT")
    private String encryptedCredentials;

    // Last connection verification
    @Column(name = "last_verified_at")
    private Instant lastVerifiedAt;

    // Sanitized connection error
    @Column(name = "last_error", length = 500)
    private String lastError;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private Instant updatedAt;

    // Constructor
    public Integration(
            Project project,
            IntegrationType type,
            String baseUrl,
            String configuration,
            String encryptedCredentials) {

        this.project = project;
        this.type = type;
        this.baseUrl = baseUrl;
        this.configuration = configuration;
        this.encryptedCredentials = encryptedCredentials;
    }

    // Update integration settings
    public void updateConfiguration(
            String baseUrl,
            String configuration,
            String encryptedCredentials) {

        this.baseUrl = baseUrl;
        this.configuration = configuration;
        this.encryptedCredentials = encryptedCredentials;

        this.status = IntegrationStatus.PENDING;
        this.lastError = null;
        this.lastVerifiedAt = null;
    }

    // Mark successful connection
    public void markConnected() {

        this.status = IntegrationStatus.CONNECTED;
        this.lastVerifiedAt = Instant.now();
        this.lastError = null;
    }

    // Mark failed connection
    public void markFailed(String error) {

        this.status = IntegrationStatus.FAILED;
        this.lastVerifiedAt = Instant.now();
        this.lastError = error;
    }

    // Disable integration
    public void disable() {
        this.status = IntegrationStatus.DISABLED;
    }

    // Enable integration for reverification
    public void enable() {

        this.status = IntegrationStatus.PENDING;
        this.lastError = null;
        this.lastVerifiedAt = null;
    }

    // Check connection status
    public boolean isConnected() {

        return this.status == IntegrationStatus.CONNECTED;
    }

    // Check credential availability
    public boolean hasCredentials() {

        return encryptedCredentials != null
                && !encryptedCredentials.isBlank();
    }

    // Internal access for credential decryption
    public String readEncryptedCredentials() {

        return encryptedCredentials;
    }
}