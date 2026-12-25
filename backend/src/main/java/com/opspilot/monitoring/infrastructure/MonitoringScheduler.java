package com.opspilot.monitoring.infrastructure;

import com.opspilot.monitoring.config.MonitoringProperties;
import com.opspilot.monitoring.domain.HealthObservation;
import com.opspilot.monitoring.persistence.PolicyRepository;
import com.opspilot.monitoring.application.PolicyService;

import com.opspilot.registry.application.RegistryService;
import com.opspilot.registry.domain.ServiceStatus;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;

import io.micrometer.core.instrument.MeterRegistry;

import java.util.concurrent.TimeUnit;

@Component
@ConditionalOnProperty(prefix = "opspilot.monitoring", name = "enabled", havingValue = "true")
public class MonitoringScheduler {

    private static final Logger log = LoggerFactory.getLogger(
            MonitoringScheduler.class);

    private final MonitoringProperties properties;

    private final HttpHealthProbe probe;
    private final HttpHealthProbe staticProbe;
    private final PolicyRepository policies;
    private final PolicyService policyService;

    private final RegistryService registryService;

    private final ExecutorService workers;

    private final MeterRegistry metrics;

    public MonitoringScheduler(
            MonitoringProperties properties,
            @Qualifier("httpHealthProbe") HttpHealthProbe probe,
            @Qualifier("staticProbe") HttpHealthProbe staticProbe,
            PolicyRepository policies,
            PolicyService policyService,
            RegistryService registryService,
            MeterRegistry metrics,

            @Qualifier("healthWorkers") ExecutorService workers) {

        this.properties = properties;
        this.probe = probe;
        this.staticProbe = staticProbe;
        this.policies = policies;
        this.policyService = policyService;
        this.registryService = registryService;
        this.workers = workers;
        this.metrics = metrics;
    }

    @Scheduled(fixedDelayString = "${opspilot.monitoring.interval-ms:15000}")
    public void monitorServices() {

        List<Callable<Void>> tasks = properties.targets()
                .stream()
                .<Callable<Void>>map(target -> () -> {

                    processTarget(target);

                    return null;
                })
                .toList();

        try {

            workers.invokeAll(tasks);

        } catch (InterruptedException exception) {

            Thread.currentThread().interrupt();

            log.info("Monitoring round interrupted");
        }
    }

    @Scheduled(fixedDelayString = "${opspilot.monitoring.poll-ms:1000}")
    public void pollDatabase() {
        // One claim per free worker. Never build a queue of leased services.
        Callable<Void> worker = () -> {
            try {
                for (int i = 0; i < 16 && !Thread.currentThread().isInterrupted(); i++) {
                    var next = policies.claim();
                    if (next.isEmpty()) {
                        break;
                    }
                    var claim = next.get();
                    try {
                        var observation = probe.check(HealthEndpoint.validate(claim.url()));
                        measure(observation);
                        policyService.finish(claim, observation);
                    } catch (RuntimeException failed) {
                        metrics.counter("opspilot.monitoring.processing.errors").increment();
                        log.warn("Health check failed for service {}", claim.serviceId(), failed);
                    }
                }
            } catch (RuntimeException failed) {
                log.error("Could not claim a health check", failed);
            }
            return null;
        };

        try {
            workers.invokeAll(java.util.Collections.nCopies(properties.parallelism(), worker));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private void processTarget(
            MonitoringProperties.Target target) {

        try {

            var service = registryService.getService(
                    target.serviceId());

            if (service.status() != ServiceStatus.ACTIVE || policies.find(target.serviceId()).isPresent()) {
                return;
            }

            // Network operation occurs outside a DB transaction.

            var observation = staticProbe.check(target.url());

            measure(observation);
            policyService.recordStatic(target.serviceId(), observation);

        } catch (RuntimeException exception) {
            metrics.counter("opspilot.monitoring.processing.errors").increment();
            log.error("Monitoring processing failed for service {}", target.serviceId(), exception);
        }
    }

    private void measure(HealthObservation observation) {
        String outcome = observation.outcome().name();
        metrics.counter("opspilot.monitoring.probes", "outcome", outcome).increment();
        metrics.timer("opspilot.monitoring.probe.duration", "outcome", outcome)
                .record(observation.latencyMs(), TimeUnit.MILLISECONDS);
    }
}
