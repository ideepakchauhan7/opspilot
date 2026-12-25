package com.opspilot.monitoring.infrastructure;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class HealthEndpointTest {

    @Test
    void rejectsAmbiguousOrLocalUrls() {
        for (String url : List.of("file:///etc/passwd", "https://localhost/health", "http://127.1/",
                "http://2130706433/", "http://[::1]/", "http://169.254.169.254/",
                "https://user@example.com/", "https://example.com:8080/health",
                "https://example.com/../admin", "https://example.com/%2e%2e/",
                "https://example.com/x?token=a", "https://example.com/#fragment")) {
            assertThrows(IllegalArgumentException.class, () -> HealthEndpoint.validate(url), url);
        }
    }

    @Test
    void rejectsEntireMixedDnsAnswer() throws Exception {
        var external = InetAddress.getByName("93.184.216.34");
        assertEquals(external, HealthEndpoint.publicAddresses(new InetAddress[]{external})[0]);
        for (String ip : List.of("0.0.0.0", "127.0.0.1", "10.1.2.3", "100.100.100.200",
                "169.254.169.254", "172.17.0.1", "192.168.0.2", "224.0.0.1", "::1", "fc00::1",
                "fe80::1", "::ffff:127.0.0.1", "64:ff9b::a9fe:a9fe", "2002:7f00:1::")) {
            var mixed = new InetAddress[]{external, InetAddress.getByName(ip)};
            assertThrows(UnknownHostException.class, () -> HealthEndpoint.publicAddresses(mixed), ip);
        }
    }

    @Test
    void privateConnectionsAndRedirectsAreBlocked() throws Exception {
        var count = new AtomicInteger();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            count.incrementAndGet();
            exchange.getResponseHeaders().set("Location", "/internal");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.start();
        var timeout = Duration.ofSeconds(2);
        var local = java.net.URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/");
        try (var publicProbe = new HttpHealthProbe(timeout, timeout);
             var staticProbe = HttpHealthProbe.forStaticTargets(timeout, timeout)) {
            assertFalse(publicProbe.check(local).healthy());
            assertEquals(0, count.get());
            assertEquals(302, staticProbe.check(local).httpStatus());
            assertEquals(1, count.get());
        } finally {
            server.stop(0);
        }
    }
}
