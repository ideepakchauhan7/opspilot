package com.opspilot.monitoring.infrastructure;

import com.opspilot.monitoring.application.PolicyService;
import com.opspilot.monitoring.config.MonitoringProperties;
import com.opspilot.monitoring.domain.HealthObservation;
import com.opspilot.monitoring.persistence.PolicyRepository;
import com.opspilot.monitoring.persistence.PolicyRepository.Claim;
import com.opspilot.registry.application.RegistryService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.mockito.Mockito.*;

class MonitoringSchedulerTest {

    @Test
    void pollingOnlySubmitsWorkForAvailableSlots() {
        var properties = new MonitoringProperties(true, 3, 2, 2,
                Duration.ofSeconds(1), Duration.ofSeconds(2), List.of());
        var workers = mock(java.util.concurrent.ExecutorService.class);
        var jobs = new ConcurrentLinkedQueue<Runnable>();
        doAnswer(call -> {
            jobs.add(call.getArgument(0, Runnable.class));
            return null;
        }).when(workers).execute(any(Runnable.class));

        var metrics = new SimpleMeterRegistry();
        try {
            var policies = mock(PolicyRepository.class);
            var scheduler = new MonitoringScheduler(properties, mock(HttpHealthProbe.class),
                    mock(HttpHealthProbe.class), policies, mock(PolicyService.class),
                    mock(RegistryService.class), metrics, workers);
            scheduler.pollDatabase();
            scheduler.pollDatabase();
            org.junit.jupiter.api.Assertions.assertEquals(2, jobs.size());
            verifyNoInteractions(policies);

            jobs.remove().run();
            verify(policies).claim();
            scheduler.pollDatabase();
            org.junit.jupiter.api.Assertions.assertEquals(2, jobs.size());
        } finally {
            metrics.close();
        }
    }

    @Test
    void workersOverlapAndOneBadEndpointDoesNotBlockPersistence() throws InterruptedException {
        var properties = new MonitoringProperties(true, 3, 2, 2,
                Duration.ofSeconds(1), Duration.ofSeconds(2), List.of());
        var policies = mock(PolicyRepository.class);
        var service = mock(PolicyService.class);
        var probe = mock(HttpHealthProbe.class);
        var first = new Claim(UUID.randomUUID(), UUID.randomUUID(), "https://a.example.org/health");
        var second = new Claim(UUID.randomUUID(), UUID.randomUUID(), "https://b.example.org/health");
        var third = new Claim(UUID.randomUUID(), UUID.randomUUID(), "https://c.example.org/health");
        var due = new ConcurrentLinkedQueue<>(List.of(first, second, third));
        when(policies.claim()).thenAnswer(call -> Optional.ofNullable(due.poll()));

        var barrier = new CyclicBarrier(2);
        var success = new HealthObservation(Instant.now(), HealthObservation.Outcome.SUCCESS, 200, 1);
        when(probe.check(any())).thenAnswer(call -> {
            var uri = call.getArgument(0, java.net.URI.class);
            if (!uri.getHost().startsWith("c.")) {
                barrier.await(5, TimeUnit.SECONDS);
            }
            if (uri.getHost().startsWith("a.")) {
                throw new IllegalStateException("Simulated failure");
            }
            return success;
        });

        var metrics = new SimpleMeterRegistry();
        try (var workers = Executors.newFixedThreadPool(2)) {
            var scheduler = new MonitoringScheduler(properties, probe, mock(HttpHealthProbe.class),
                    policies, service, mock(RegistryService.class), metrics, workers);
            scheduler.pollDatabase();
            workers.shutdown();
            org.junit.jupiter.api.Assertions.assertTrue(workers.awaitTermination(10, TimeUnit.SECONDS));
            verify(service).finish(second, success);
            verify(service).finish(third, success);
            verifyNoMoreInteractions(service);
        } finally {
            metrics.close();
        }
    }
}
