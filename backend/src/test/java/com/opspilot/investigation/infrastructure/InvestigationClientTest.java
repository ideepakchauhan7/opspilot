package com.opspilot.investigation.infrastructure;

import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static com.opspilot.investigation.application
        .InvestigationModels.*;

import static org.assertj.core.api.Assertions.*;

class InvestigationClientTest {

    private static final String TOKEN =
            "test-only-internal-token-12345";

    private HttpServer server;

    @AfterEach
    void cleanup() {

        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void shouldAcceptValidInvestigationResponse()
            throws Exception {

        UUID incidentId = UUID.randomUUID();

        startServer(validResponse(incidentId), 200);

        try (var client = new InvestigationClient(
                true,
                baseUrl(),
                TOKEN
        )) {

            var response = client.investigate(
                    context(incidentId)
            );

            assertThat(response.incidentId())
                    .isEqualTo(incidentId);

            assertThat(response.mode())
                    .isEqualTo(Mode.LLM);
        }
    }

    @Test
    void shouldRejectUnknownEvidenceReference()
            throws Exception {

        UUID incidentId = UUID.randomUUID();

        String invalidResponse =
                validResponse(incidentId)
                        .replace("\"E1\"", "\"E999\"");

        startServer(invalidResponse, 200);

        try (var client = new InvestigationClient(
                true,
                baseUrl(),
                TOKEN
        )) {

            assertThatThrownBy(() ->
                    client.investigate(context(incidentId))
            ).isInstanceOfSatisfying(
                    ResponseStatusException.class,
                    exception -> assertThat(
                            exception.getStatusCode()
                    ).isEqualTo(HttpStatus.BAD_GATEWAY)
            );
        }
    }

    @Test
    void shouldHandleUnavailableAiService()
            throws Exception {

        startServer("Unavailable", 503);

        try (var client = new InvestigationClient(
                true,
                baseUrl(),
                TOKEN
        )) {

            assertThatThrownBy(() ->
                    client.investigate(
                            context(UUID.randomUUID())
                    )
            ).isInstanceOfSatisfying(
                    ResponseStatusException.class,
                    exception -> assertThat(
                            exception.getStatusCode()
                    ).isEqualTo(
                            HttpStatus.SERVICE_UNAVAILABLE
                    )
            );
        }
    }

    private Context context(UUID incidentId) {

        return new Context(
                incidentId,
                List.of(
                        new Evidence(
                                "E1",
                                "INCIDENT",
                                "Payment incident"
                        )
                )
        );
    }

    private String validResponse(UUID incidentId) {

        return """
                {
                    "incidentId": "%s",
                    "mode": "LLM",
                    "analysis": {
                        "summary": {
                            "text": "Incident under investigation",
                            "evidenceIds": ["E1"]
                        },
                        "hypotheses": [],
                        "nextSteps": [
                            {
                                "text": "Inspect application logs",
                                "evidenceIds": ["E1"]
                            }
                        ],
                        "limitations": [
                            "Insufficient evidence"
                        ]
                    },
                    "warning": null
                }
                """.formatted(incidentId);
    }

    private void startServer(
            String response,
            int status
    ) throws Exception {

        server = HttpServer.create(
                new InetSocketAddress("127.0.0.1", 0),
                0
        );

        server.createContext(
                "/internal/v1/investigate",
                exchange -> {

                    exchange.getRequestBody().readAllBytes();

                    if (!TOKEN.equals(
                            exchange.getRequestHeaders()
                                    .getFirst("X-Internal-Token")
                    )) {

                        exchange.sendResponseHeaders(401, -1);
                        exchange.close();
                        return;
                    }

                    byte[] bytes = response.getBytes(
                            StandardCharsets.UTF_8
                    );

                    exchange.getResponseHeaders().set(
                            "Content-Type",
                            "application/json"
                    );

                    exchange.sendResponseHeaders(
                            status,
                            bytes.length
                    );

                    try (var output =
                                 exchange.getResponseBody()) {

                        output.write(bytes);
                    }

                    exchange.close();
                }
        );

        server.start();
    }

    private String baseUrl() {

        return "http://127.0.0.1:"
                + server.getAddress().getPort();
    }
}