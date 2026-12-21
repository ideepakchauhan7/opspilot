package com.opspilot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "server.address=127.0.0.1"
)
class OpsPilotApplicationTest {

    @LocalServerPort
    private int port;

    @Test
    void healthEndpointShouldReturnUp() throws Exception {

        HttpResponse<String> response =
                get("/actuator/health");

        assertEquals(200, response.statusCode());

        assertTrue(
                Pattern.compile(
                        "\"status\"\\s*:\\s*\"UP\""
                ).matcher(response.body()).find()
        );
    }

    @Test
    void environmentEndpointShouldNotBeExposed()
            throws Exception {

        HttpResponse<String> response =
                get("/actuator/env");

        assertEquals(404, response.statusCode());
    }

    private HttpResponse<String> get(String path)
            throws Exception {

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(
                        "http://127.0.0.1:" + port + path
                ))
                .timeout(Duration.ofSeconds(5))
                .GET()
                .build();

        try (HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2))
                .build()) {

            return client.send(
                    request,
                    HttpResponse.BodyHandlers.ofString()
            );
        }
    }
}