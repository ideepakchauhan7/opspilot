package com.opspilot.incident.domain;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

class IncidentTest {

    private static final Instant NOW =
            Instant.parse("2026-01-01T10:00:00Z");

    @Test
    void shouldCreateIncidentWithImpactSnapshot() {

        UUID rootId = UUID.randomUUID();

        UUID impactedId = UUID.randomUUID();

        Incident incident = Incident.open(
                rootId,
                "Payment outage",
                "Payment service is unavailable",
                IncidentSeverity.SEV1,
                Set.of(rootId, impactedId),
                NOW
        );

        assertThat(incident.getStatus())
                .isEqualTo(IncidentStatus.OPEN);

        assertThat(incident.getRootServiceId())
                .isEqualTo(rootId);

        assertThat(incident.getImpactedServiceIds())
                .containsExactly(impactedId);

        assertThat(incident.getCreatedAt())
                .isEqualTo(NOW);

        assertThat(incident.getResolvedAt()).isNull();
    }

    @Test
    void shouldCompleteIncidentLifecycle() {

        Incident incident = createIncident();

        incident.acknowledge(NOW.plusSeconds(60));

        assertThat(incident.getStatus())
                .isEqualTo(IncidentStatus.ACKNOWLEDGED);

        incident.resolve(
                "Restored database connectivity",
                NOW.plusSeconds(300)
        );

        assertThat(incident.getStatus())
                .isEqualTo(IncidentStatus.RESOLVED);

        assertThat(incident.getResolvedAt())
                .isEqualTo(NOW.plusSeconds(300));

        assertThat(incident.getResolutionNote())
                .isEqualTo("Restored database connectivity");
    }

    @Test
    void shouldRejectInvalidLifecycleTransitions() {

        Incident incident = createIncident();

        assertThatThrownBy(() ->
                incident.resolve(
                        "Fixed",
                        NOW.plusSeconds(60)
                )
        ).isInstanceOf(IllegalStateException.class);

        incident.acknowledge(NOW.plusSeconds(60));

        assertThatThrownBy(() ->
                incident.acknowledge(
                        NOW.plusSeconds(120)
                )
        ).isInstanceOf(IllegalStateException.class);

        assertThatThrownBy(() ->
                incident.resolve(
                        " ",
                        NOW.plusSeconds(120)
                )
        ).isInstanceOf(IllegalArgumentException.class);

        assertThat(incident.getStatus())
                .isEqualTo(IncidentStatus.ACKNOWLEDGED);
    }

    private Incident createIncident() {

        return Incident.open(
                UUID.randomUUID(),
                "Payment failure",
                "Database connection unavailable",
                IncidentSeverity.SEV1,
                Set.of(),
                NOW
        );
    }
}