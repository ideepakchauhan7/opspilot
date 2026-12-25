package com.opspilot.integration.application;

import com.opspilot.integration.infrastructure.IntegrationGrantRepository;
import com.opspilot.monitoring.application.PolicyService;
import com.opspilot.monitoring.domain.HealthObservation;
import com.opspilot.monitoring.domain.HealthObservation.Outcome;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Service
public class HealthEventService {

    public record Event(
            @NotNull UUID eventId,
            @NotNull @PastOrPresent Instant checkedAt,
            @NotNull Outcome outcome,
            @Min(100) @Max(599) Integer httpStatus,
            @NotNull @Min(0) @Max(3600000) Long latencyMs
    ) {
        @AssertTrue(message = "HTTP status must agree with outcome")
        public boolean isConsistent() {
            return switch (outcome) {
                case SUCCESS -> httpStatus != null && httpStatus >= 200 && httpStatus < 300;
                case HTTP_ERROR -> httpStatus != null && (httpStatus < 200 || httpStatus >= 300);
                case IO_ERROR, TIMEOUT -> httpStatus == null;
                case null -> false;
            };
        }
    }

    public record Receipt(UUID eventId, boolean duplicate) {}

    private final IntegrationAccessService access;
    private final IntegrationGrantRepository grants;
    private final PolicyService policies;

    public HealthEventService(IntegrationAccessService access, IntegrationGrantRepository grants,
                              PolicyService policies) {
        this.access = access;
        this.grants = grants;
        this.policies = policies;
    }

    @Transactional
    public Receipt receive(Jwt jwt, UUID serviceId, Event event) {
        access.requireServiceAccess(jwt, serviceId);
        if (event.checkedAt().isBefore(Instant.now().minus(24, ChronoUnit.HOURS))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Event is older than 24 hours");
        }

        if (!grants.remember(serviceId, jwt.getClaimAsString("azp"), jwt.getSubject(), event.eventId())) {
            return new Receipt(event.eventId(), true);
        }

        // PostgreSQL timestamps have microsecond precision. Keep replay ordering stable across reloads.
        policies.recordPush(serviceId, new HealthObservation(
                event.checkedAt().truncatedTo(ChronoUnit.MICROS),
                event.outcome(), event.httpStatus(), event.latencyMs()));
        return new Receipt(event.eventId(), false);
    }
}
