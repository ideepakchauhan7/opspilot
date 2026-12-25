package com.opspilot.integration.api;

import com.opspilot.integration.application
        .IntegrationAccessService;

import org.springframework.security.core.annotation
        .AuthenticationPrincipal;

import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;
import jakarta.validation.Valid;
import com.opspilot.integration.application.HealthEventService;

@RestController
@RequestMapping("/api/v1/integrations")
public class IntegrationController {

    private final IntegrationAccessService accessService;

    private final HealthEventService events;

    public IntegrationController(HealthEventService events,
            IntegrationAccessService accessService
    ) {
        this.accessService = accessService;
        this.events = events;
    }

    @PostMapping("/services/{serviceId}/events")
    public HealthEventService.Receipt receive(
            @PathVariable UUID serviceId,
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody HealthEventService.Event event) {
        return events.receive(jwt, serviceId, event);
    }

    @GetMapping("/services/{serviceId}/access")
    public IntegrationAccessResponse checkAccess(
            @PathVariable UUID serviceId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        accessService.requireServiceAccess(
                jwt,
                serviceId
        );

        return new IntegrationAccessResponse(
                serviceId,
                true
        );
    }

    public record IntegrationAccessResponse(
            UUID serviceId,
            boolean permitted
    ) {}
}