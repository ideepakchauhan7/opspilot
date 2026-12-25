package com.opspilot.incident.domain;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(name = "incidents")
public class Incident {

    @Id
    private UUID id;

    @Column(name = "root_service_id",
            nullable = false,
            updatable = false)
    private UUID rootServiceId;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, length = 2000)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private IncidentSeverity severity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private IncidentStatus status;

    @Column(name = "created_at",
            nullable = false,
            updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "acknowledged_at")
    private Instant acknowledgedAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "resolution_note", length = 2000)
    private String resolutionNote;

    @Version
    private Long version;

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(
            name = "incident_impacted_services",
            joinColumns = @JoinColumn(name = "incident_id")
    )
    @Column(name = "service_id", nullable = false)
    private Set<UUID> impactedServiceIds = new HashSet<>();

    @Column(
    name = "project_id",
    insertable = false,
    updatable = false
)
private UUID projectId;

    protected Incident() {
    }

    public static Incident open(
            UUID rootServiceId,
            String title,
            String description,
            IncidentSeverity severity,
            Set<UUID> impactedServiceIds,
            Instant now
    ) {

        Incident incident = new Incident();

        incident.id = UUID.randomUUID();

        incident.rootServiceId =
                Objects.requireNonNull(rootServiceId);

        incident.title =
                requireText(title, 200, "Title");

        incident.description =
                requireText(description, 2000, "Description");

        incident.severity =
                Objects.requireNonNull(severity);

        incident.status = IncidentStatus.OPEN;

        incident.createdAt =
                Objects.requireNonNull(now);

        incident.updatedAt = now;

        incident.impactedServiceIds.addAll(
                Set.copyOf(impactedServiceIds)
        );

        incident.impactedServiceIds.remove(rootServiceId);

        return incident;
    }

    public void acknowledge(Instant now) {

        if (status != IncidentStatus.OPEN) {
            throw new IllegalStateException(
                    "Only open incidents can be acknowledged"
            );
        }

        validateTimestamp(now);

        status = IncidentStatus.ACKNOWLEDGED;
        acknowledgedAt = now;
        updatedAt = now;
    }

    public void resolve(
            String resolutionNote,
            Instant now
    ) {

        if (status != IncidentStatus.ACKNOWLEDGED) {

            throw new IllegalStateException(
                    "Only acknowledged incidents can be resolved"
            );
        }

        String validatedNote = requireText(
                resolutionNote,
                2000,
                "Resolution note"
        );

        validateTimestamp(now);

        status = IncidentStatus.RESOLVED;

        this.resolutionNote = validatedNote;
        resolvedAt = now;
        updatedAt = now;
    }

    private void validateTimestamp(Instant now) {

        Objects.requireNonNull(now);

        if (now.isBefore(updatedAt)) {
            throw new IllegalStateException(
                    "Incident timestamps cannot move backwards"
            );
        }
    }

    private static String requireText(
            String value,
            int maxLength,
            String field
    ) {

        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(
                    field + " is required"
            );
        }

        String normalized = value.trim();

        if (normalized.length() > maxLength) {
            throw new IllegalArgumentException(
                    field + " exceeds maximum length"
            );
        }

        return normalized;
    }

    public UUID getId() {
        return id;
    }

    public UUID getRootServiceId() {
        return rootServiceId;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public IncidentSeverity getSeverity() {
        return severity;
    }

    public IncidentStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getAcknowledgedAt() {
        return acknowledgedAt;
    }

    public Instant getResolvedAt() {
        return resolvedAt;
    }

    public String getResolutionNote() {
        return resolutionNote;
    }

    public Long getVersion() {
        return version;
    }

    public Set<UUID> getImpactedServiceIds() {
        return Set.copyOf(impactedServiceIds);
    }
}