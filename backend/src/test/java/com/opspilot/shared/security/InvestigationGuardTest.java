package com.opspilot.shared.security;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import org.junit.jupiter.api.Test;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.*;

class InvestigationGuardTest {

    @Test
    void shouldRejectRequestsAfterTokenCapacityIsConsumed() {

        var metrics = new SimpleMeterRegistry();
        try {

            var guard = new InvestigationGuard(
                    2,
                    1,
                    1,
                    metrics
            );

            assertThat(
                    guard.execute(() -> "first")
            ).isEqualTo("first");

            assertThat(
                    guard.execute(() -> "second")
            ).isEqualTo("second");

            assertThatThrownBy(() ->
                    guard.execute(() -> "third")
            ).isInstanceOfSatisfying(

                    ResponseStatusException.class,

                    exception -> assertThat(
                            exception.getStatusCode()
                    ).isEqualTo(
                            HttpStatus.TOO_MANY_REQUESTS
                    )
            );
        } finally {
            metrics.close();
        }
    }

    @Test
    void shouldRejectExcessConcurrentInvestigations()
            throws Exception {

        var metrics = new SimpleMeterRegistry();
        try (var executor = Executors.newSingleThreadExecutor()) {

            var guard = new InvestigationGuard(
                    5,
                    5,
                    1,
                    metrics
            );

            var entered = new CountDownLatch(1);

            var release = new CountDownLatch(1);

            var first = executor.submit(() ->
                    guard.execute(() -> {

                        entered.countDown();

                        try {

                            release.await();

                        } catch (InterruptedException exception) {

                            Thread.currentThread().interrupt();

                            throw new IllegalStateException(
                                    exception
                            );
                        }

                        return "Completed";
                    })
            );

            try {

                assertThat(
                        entered.await(5, TimeUnit.SECONDS)
                ).isTrue();

                assertThatThrownBy(() ->
                        guard.execute(() -> "Rejected")
                ).isInstanceOfSatisfying(

                        ResponseStatusException.class,

                        exception -> assertThat(
                                exception.getStatusCode()
                        ).isEqualTo(
                                HttpStatus.TOO_MANY_REQUESTS
                        )
                );

            } finally {

                release.countDown();
            }

            assertThat(
                    first.get(5, TimeUnit.SECONDS)
            ).isEqualTo("Completed");
        } finally {
            metrics.close();
        }
    }
}