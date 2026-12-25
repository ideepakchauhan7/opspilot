package com.opspilot.investigation.application;

import com.opspilot.incident.application.IncidentService;

import com.opspilot.monitoring.application.MonitoringService;
import com.opspilot.monitoring.domain.HealthMonitor;

import com.opspilot.registry.application.RegistryService;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static com.opspilot.investigation.application
        .InvestigationModels.*;

@Service
public class InvestigationContextService {

    private final IncidentService incidentService;

    private final RegistryService registryService;

    private final MonitoringService monitoringService;

    private final boolean includeFreeText;

    public InvestigationContextService(
            IncidentService incidentService,
            RegistryService registryService,
            MonitoringService monitoringService,

            @Value("${opspilot.ai.include-free-text:false}")
            boolean includeFreeText
    ) {

        this.incidentService = incidentService;
        this.registryService = registryService;
        this.monitoringService = monitoringService;
        this.includeFreeText = includeFreeText;
    }

    @Transactional(readOnly = true)
    public Context build(UUID incidentId) {

        var detail = incidentService.getIncident(incidentId);

        var incident = detail.incident();

        var root = registryService.getService(
                incident.rootServiceId()
        );

        var providers = registryService
                .directProvidersForInvestigation(root.id());

        var serviceIds = Stream.concat(
                Stream.of(root.id()),

                providers.stream()
                        .map(provider -> provider.id())

        ).toList();

        var healthSnapshots =
                monitoringService.findHealthSnapshots(serviceIds);

        List<Evidence> evidence = new ArrayList<>();

        String incidentText = """
                Root service=%s; severity=%s;
                status=%s; createdAt=%s.
                """.formatted(
                        root.serviceKey(),
                        incident.severity(),
                        incident.status(),
                        incident.createdAt()
                );

        if (includeFreeText) {

            incidentText += " Description="
                    + truncate(detail.description(), 350);
        }

        add(evidence, "INCIDENT", incidentText);

        add(
                evidence,
                "HEALTH",
                root.serviceKey() + ": "
                        + describeHealth(
                                healthSnapshots.get(root.id())
                        )
        );

        add(
                evidence,
                "IMPACT",
                "Incident creation impact snapshot: "
                        + detail.impactedCount()
                        + " potentially affected services. "
                        + "First 10 service identifiers: "
                        + detail.impactedServiceIds()
                                .stream()
                                .limit(10)
                                .toList()
        );

        for (var provider : providers) {

            add(
                    evidence,
                    "UPSTREAM",

                    "Direct provider=" + provider.serviceKey()
                            + "; "
                            + describeHealth(
                                    healthSnapshots.get(
                                            provider.id()
                                    )
                            )
            );
        }

        add(
                evidence,
                "UPSTREAM",
                "Context includes at most five direct providers: "
                        + providers.size()
                        + " retrieved."
        );

        var historicalIncidents =
                incidentService.recentResolved(
                        root.id(),
                        incidentId
                );

        for (var history : historicalIncidents) {

            String text = """
                    Previous resolved incident=%s;
                    severity=%s; resolvedAt=%s.
                    """.formatted(
                            history.id(),
                            history.severity(),
                            history.resolvedAt()
                    );

            if (includeFreeText) {

                text += " Resolution note="
                        + truncate(
                                history.resolutionNote(),
                                350
                        );
            }

            add(evidence, "HISTORY", text);
        }

        return new Context(
                incidentId,
                List.copyOf(evidence)
        );
    }

    private static String describeHealth(
            HealthMonitor.Snapshot health
    ) {

        if (health == null) {
            return "No health observation is available.";
        }

        return """
                Latest observation: status=%s;
                outcome=%s; HTTP=%s;
                latencyMs=%s; checkedAt=%s.
                """.formatted(
                        health.status(),
                        health.lastOutcome(),
                        health.lastHttpStatus(),
                        health.lastLatencyMs(),
                        health.lastCheckedAt()
                );
    }

    private static void add(
            List<Evidence> evidence,
            String kind,
            String text
    ) {

        evidence.add(
                new Evidence(
                        "E" + (evidence.size() + 1),
                        kind,
                        truncate(text, 1000)
                )
        );
    }

    private static String truncate(
            String value,
            int maximum
    ) {

        if (value == null) {
            return "";
        }

        return value.length() <= maximum
                ? value
                : value.substring(0, maximum);
    }
}