package com.opspilot.investigation.api;

import com.opspilot.investigation.application
        .InvestigationContextService;

import com.opspilot.investigation.infrastructure
        .InvestigationClient;

import com.opspilot.shared.security.InvestigationGuard;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;

import static com.opspilot.investigation.application
        .InvestigationModels.*;

@RestController
@RequestMapping("/api/v1/incidents")
public class InvestigationController {

    private final InvestigationContextService contextService;

    private final InvestigationClient client;

    private final InvestigationGuard guard;

    private final MeterRegistry metrics;

    public InvestigationController(
            InvestigationContextService contextService,
            InvestigationClient client,
            InvestigationGuard guard,
            MeterRegistry metrics
    ) {

        this.contextService = contextService;
        this.client = client;
        this.guard = guard;
        this.metrics = metrics;
    }

    @PostMapping("/{incidentId}/investigate")
    public Result investigate(
            @PathVariable UUID incidentId
    ) {

        return guard.execute(() -> {

            var timer = Timer.start(metrics);

            String mode = "ERROR";

            try {

                var context =
                        contextService.build(incidentId);

                var response =
                        client.investigate(context);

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