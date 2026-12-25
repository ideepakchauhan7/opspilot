package com.opspilot.registry.domain;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

@Entity
@Table(name = "monitored_services")
public class MonitoredService {

    private static final Pattern SERVICE_KEY_PATTERN = Pattern.compile("^[a-z][a-z0-9-]{0,62}$");

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "service_key", nullable = false, updatable = false, length = 63)
    private String serviceKey;

    @Column(name = "display_name", nullable = false, length = 150)
    private String displayName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 20)
    private ServiceEnvironment environment;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ServiceStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(nullable = false)
    private Long version;

    @Column(name = "project_id", nullable = false, updatable = false)
    private UUID projectId;

    public UUID getProjectId() {
        return projectId;
    }

    protected MonitoredService() {
        // Required for JPA entity instantiation.
    }

    public static MonitoredService register(
            String serviceKey,
            String displayName,
            ServiceEnvironment environment,
            Instant now,
            UUID projectId) {

        MonitoredService service = new MonitoredService();

        service.id = UUID.randomUUID();

        service.serviceKey = validateServiceKey(serviceKey);

        service.displayName = validateDisplayName(displayName);

        service.environment = Objects.requireNonNull(
                environment,
                "Environment is required");

        service.status = ServiceStatus.ACTIVE;

        service.createdAt = Objects.requireNonNull(
                now,
                "Timestamp is required");

        service.updatedAt = now;

        service.projectId = Objects.requireNonNull(
                projectId,
                "Project ID is required");

        return service;
    }

    public void rename(String newName, Instant now) {

        String validatedName = validateDisplayName(newName);

        Objects.requireNonNull(now, "Timestamp is required");

        if (!displayName.equals(validatedName)) {

            displayName = validatedName;

            updatedAt = now;
        }
    }

    public void activate(Instant now) {

        changeStatus(ServiceStatus.ACTIVE, now);
    }

    public void deactivate(Instant now) {

        changeStatus(ServiceStatus.INACTIVE, now);
    }

    private void changeStatus(
            ServiceStatus newStatus,
            Instant now) {

        Objects.requireNonNull(now, "Timestamp is required");

        if (status != newStatus) {

            status = newStatus;

            updatedAt = now;
        }
    }

    private static String validateServiceKey(String key) {

        if (key == null ||
                !SERVICE_KEY_PATTERN.matcher(key).matches()) {

            throw new IllegalArgumentException(
                    "Invalid service key");
        }

        return key;
    }

    private static String validateDisplayName(String name) {

        if (name == null) {

            throw new IllegalArgumentException(
                    "Display name is required");
        }

        String normalized = name.strip();

        if (normalized.isEmpty() ||
                normalized.length() > 150) {

            throw new IllegalArgumentException(
                    "Display name must contain 1 to 150 characters");
        }

        return normalized;
    }

    public boolean isActive() {
        return status.isActive();
    }

    public UUID getId() {
        return id;
    }

    public String getServiceKey() {
        return serviceKey;
    }

    public String getDisplayName() {
        return displayName;
    }

    public ServiceEnvironment getEnvironment() {
        return environment;
    }

    public ServiceStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Long getVersion() {
        return version;
    }
}