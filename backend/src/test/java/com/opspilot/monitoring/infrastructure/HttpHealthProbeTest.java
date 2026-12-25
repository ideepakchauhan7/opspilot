package com.opspilot.monitoring.infrastructure;

import com.opspilot.monitoring.domain.HealthObservation;

import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.URI;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class HttpHealthProbeTest {

    @Test
    void shouldDistinguishHealthyAndUnhealthyResponses()
            throws Exception {

        HttpServer server = HttpServer.create(
                new InetSocketAddress("127.0.0.1", 0),
                0
        );

        server.createContext("/healthy", exchange -> {

            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });

        server.createContext("/unhealthy", exchange -> {

            exchange.sendResponseHeaders(503, -1);
            exchange.close();
        });

        server.start();

        try (var probe = new HttpHealthProbe(
                Duration.ofSeconds(2),
                Duration.ofSeconds(3),
                org.apache.hc.client5.http.SystemDefaultDnsResolver.INSTANCE
        )) {

            String baseUrl = "http://127.0.0.1:"
                    + server.getAddress().getPort();

            var healthy = probe.check(
                    URI.create(baseUrl + "/healthy")
            );

            var unhealthy = probe.check(
                    URI.create(baseUrl + "/unhealthy")
            );

            assertThat(healthy.healthy()).isTrue();

            assertThat(unhealthy.healthy()).isFalse();

            assertThat(unhealthy.httpStatus())
                    .isEqualTo(503);

        } finally {

            server.stop(0);
        }
    }

    @Test
    void shouldDetectRequestTimeout()
            throws Exception {

        HttpServer server = HttpServer.create(
                new InetSocketAddress("127.0.0.1", 0),
                0
        );

        server.createContext("/slow", exchange -> {

            try {

                Thread.sleep(1000);

                exchange.sendResponseHeaders(200, -1);

            } catch (InterruptedException exception) {

                Thread.currentThread().interrupt();

            } finally {

                exchange.close();
            }
        });

        server.start();

        try (var probe = new HttpHealthProbe(
                Duration.ofSeconds(2),
                Duration.ofMillis(200),
                org.apache.hc.client5.http.SystemDefaultDnsResolver.INSTANCE
        )) {

            var observation = probe.check(

                    URI.create(
                            "http://127.0.0.1:"
                                    + server.getAddress().getPort()
                                    + "/slow"
                    )
            );

            assertThat(observation.outcome())
                    .isEqualTo(
                            HealthObservation.Outcome.TIMEOUT
                    );

        } finally {

            server.stop(0);
        }
    }
}
