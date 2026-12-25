package com.opspilot.monitoring.domain;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "service_health_monitors")
public class HealthMonitor {

    @Id
    @Column(name = "service_id")
    private UUID serviceId;

    @Enumerated(EnumType.STRING)
    @Column(
            name = "health_status",
            nullable = false,
            length = 20
    )
    private HealthStatus status = HealthStatus.UNKNOWN;

    @Column(name = "consecutive_failures", nullable = false)
    private int consecutiveFailures;

    @Column(name = "consecutive_successes", nullable = false)
    private int consecutiveSuccesses;

    @Column(name = "total_checks", nullable = false)
    private long totalChecks;

    @Column(name = "total_failed_checks", nullable = false)
    private long totalFailedChecks;

    @Column(name = "last_checked_at")
    private Instant lastCheckedAt;

    @Column(name = "last_latency_ms")
    private Long lastLatencyMs;

    @Column(name = "last_http_status")
    private Integer lastHttpStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "last_outcome", length = 20)
    private HealthObservation.Outcome lastOutcome;

    @Column(name = "outage_started_at")
    private Instant outageStartedAt;

    @Column(name = "last_recovered_at")
    private Instant lastRecoveredAt;

    @Column(name = "last_incident_id")
    private UUID lastIncidentId;

    protected HealthMonitor() {
    }

    public static HealthMonitor create(UUID serviceId) {

        HealthMonitor monitor = new HealthMonitor();

        monitor.serviceId =
                Objects.requireNonNull(serviceId);

        return monitor;
    }

    public Transition apply(
            HealthObservation observation,
            int failureThreshold,
            int recoveryThreshold
    ) {

        if (failureThreshold < 1
                || recoveryThreshold < 1) {

            throw new IllegalArgumentException(
                    "Invalid monitoring thresholds"
            );
        }

        // Ignore duplicate or stale observations.

        if (lastCheckedAt != null
                && !observation.checkedAt()
                        .isAfter(lastCheckedAt)) {

            return Transition.NONE;
        }

        lastCheckedAt = observation.checkedAt();
        lastLatencyMs = observation.latencyMs();
        lastHttpStatus = observation.httpStatus();
        lastOutcome = observation.outcome();

        totalChecks++;

        if (observation.healthy()) {

            consecutiveFailures = 0;

            consecutiveSuccesses = (int) Math.min(
                    (long) consecutiveSuccesses + 1,
                    recoveryThreshold
            );

            if (status == HealthStatus.UNKNOWN) {

                status = HealthStatus.UP;

            } else if (
                    status == HealthStatus.DOWN
                    && consecutiveSuccesses >= recoveryThreshold
            ) {

                status = HealthStatus.UP;

                lastRecoveredAt = observation.checkedAt();

                return Transition.RECOVERED;
            }

        } else {

            totalFailedChecks++;

            consecutiveSuccesses = 0;

            consecutiveFailures = (int) Math.min(
                    (long) consecutiveFailures + 1,
                    failureThreshold
            );

            if (status != HealthStatus.DOWN
                    && consecutiveFailures >= failureThreshold) {

                status = HealthStatus.DOWN;

                outageStartedAt = observation.checkedAt();

                return Transition.OUTAGE_STARTED;
            }
        }

        return Transition.NONE;
    }

    public void linkIncident(UUID incidentId) {
        this.lastIncidentId =
                Objects.requireNonNull(incidentId);
    }

    public Snapshot snapshot() {

        return new Snapshot(
                serviceId,
                status,
                consecutiveFailures,
                consecutiveSuccesses,
                totalChecks,
                totalFailedChecks,
                lastCheckedAt,
                lastLatencyMs,
                lastHttpStatus,
                lastOutcome,
                outageStartedAt,
                lastRecoveredAt,
                lastIncidentId
        );
    }

    public enum HealthStatus {

        UNKNOWN,
        UP,
        DOWN
    }

    public enum Transition {

        NONE,
        OUTAGE_STARTED,
        RECOVERED
    }

    public record Snapshot(
            UUID serviceId,
            HealthStatus status,
            int consecutiveFailures,
            int consecutiveSuccesses,
            long totalChecks,
            long totalFailedChecks,
            Instant lastCheckedAt,
            Long lastLatencyMs,
            Integer lastHttpStatus,
            HealthObservation.Outcome lastOutcome,
            Instant outageStartedAt,
            Instant lastRecoveredAt,
            UUID lastIncidentId
    ) {
    }
}