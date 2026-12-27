package com.opspilot.investigation.api;

import com.opspilot.investigation.application
        .InvestigationContextService;

import com.opspilot.investigation.infrastructure
        .InvestigationClient;

import com.opspilot.shared.security.InvestigationGuard;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

import org.springframework.web.bind.annotation.*;

import com.opspilot.investigation.application.ProviderSettings;
import com.opspilot.workspace.domain.ProjectRole;
import com.opspilot.workspace.service.ProjectAccess;
import com.opspilot.workspace.service.ScopedResources;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.UUID;

import static com.opspilot.investigation.application
        .InvestigationModels.*;

@RestController
@RequestMapping("/api/v1/incidents")
public class InvestigationController {

    private final InvestigationContextService contextService;

    private final InvestigationClient client;

    private final InvestigationGuard guard;
    private final ProjectAccess access;
    private final ScopedResources resources;
    private final ProviderSettings settings;

    private final MeterRegistry metrics;

    public InvestigationController(
            InvestigationContextService contextService,
            InvestigationClient client,
            InvestigationGuard guard,
            ProjectAccess access,
            ScopedResources resources,
            ProviderSettings settings,
            MeterRegistry metrics
    ) {

        this.contextService = contextService;
        this.client = client;
        this.guard = guard;
        this.metrics = metrics;
        this.access = access;
        this.resources = resources;
        this.settings = settings;
    }

    @PostMapping("/{incidentId}/investigate")
    public Result investigate(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader("X-OpsPilot-Project") UUID projectId,
            @PathVariable UUID incidentId
    ) {

        access.require(jwt, projectId, ProjectRole.ENGINEER);
        resources.requireIncident(projectId, incidentId);

        return guard.execute(() -> {

            var timer = Timer.start(metrics);

            String mode = "ERROR";

            try {

                var context =
                        contextService.build(incidentId);

                var response =
                        client.investigate(context, settings.resolve(projectId));

                mode = response.mode().name();

                return new Result(
                        response.incidentId(),
                        response.mode(),
                        response.analysis(),
                        response.warning(),
                        context.evidence()
                );

            } finally {

                timer.stop(
                        metrics.timer(
                                "opspilot.investigation.duration",
                                "mode", mode
                        )
                );
            }
        });
    }
}