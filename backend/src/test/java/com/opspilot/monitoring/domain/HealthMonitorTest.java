package com.opspilot.monitoring.domain;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static com.opspilot.monitoring.domain
        .HealthMonitor.Transition.*;

import static com.opspilot.monitoring.domain
        .HealthMonitor.HealthStatus.*;

import static com.opspilot.monitoring.domain
        .HealthObservation.Outcome.*;

import static org.assertj.core.api.Assertions.assertThat;

class HealthMonitorTest {

    private static final Instant NOW =
            Instant.parse("2026-01-01T10:00:00Z");

    @Test
    void shouldDetectOutageAndRecoveryUsingThresholds() {

        HealthMonitor monitor =
                HealthMonitor.create(UUID.randomUUID());

        monitor.apply(success(1), 3, 2);

        assertThat(monitor.snapshot().status())
                .isEqualTo(UP);

        assertThat(monitor.apply(failure(2), 3, 2))
                .isEqualTo(NONE);

        assertThat(monitor.apply(failure(3), 3, 2))
                .isEqualTo(NONE);

        assertThat(monitor.apply(failure(4), 3, 2))
                .isEqualTo(OUTAGE_STARTED);

        assertThat(monitor.snapshot().status())
                .isEqualTo(DOWN);

        assertThat(monitor.apply(failure(5), 3, 2))
                .isEqualTo(NONE);

        monitor.apply(success(6), 3, 2);

        assertThat(monitor.snapshot().status())
                .isEqualTo(DOWN);

        assertThat(monitor.apply(success(7), 3, 2))
                .isEqualTo(RECOVERED);

        assertThat(monitor.snapshot().status())
                .isEqualTo(UP);
    }

    @Test
    void shouldResetFailureCounterAndIgnoreStaleResults() {

        HealthMonitor monitor =
                HealthMonitor.create(UUID.randomUUID());

        monitor.apply(failure(1), 3, 2);

        monitor.apply(failure(2), 3, 2);

        monitor.apply(success(3), 3, 2);

        assertThat(monitor.snapshot().consecutiveFailures())
                .isZero();

        monitor.apply(failure(2), 3, 2);

        assertThat(monitor.snapshot().consecutiveFailures())
                .isZero();

        assertThat(monitor.snapshot().totalChecks())
                .isEqualTo(3);
    }

    private HealthObservation success(long second) {

        return new HealthObservation(
                NOW.plusSeconds(second),
                SUCCESS,
                200,
                10
        );
    }

    private HealthObservation failure(long second) {

        return new HealthObservation(
                NOW.plusSeconds(second),
                HTTP_ERROR,
                503,
                10
        );
    }
}