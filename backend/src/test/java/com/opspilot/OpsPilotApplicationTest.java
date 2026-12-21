package com.opspilot;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.SQLException;
import java.time.Duration;
import java.util.UUID;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
@SpringBootTest(
    webEnvironment =
        SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "server.address=127.0.0.1"
)
class OpsPilotApplicationTest {

    @Container
    static final PostgreSQLContainer postgres =
        new PostgreSQLContainer("postgres:17")
            .withDatabaseName("opspilot_test")
            .withUsername("test")
            .withPassword("test");

    @DynamicPropertySource
    static void databaseProperties(
            DynamicPropertyRegistry registry
    ) {

        registry.add(
            "spring.datasource.url",
            postgres::getJdbcUrl
        );

        registry.add(
            "spring.datasource.username",
            postgres::getUsername
        );

        registry.add(
            "spring.datasource.password",
            postgres::getPassword
        );
    }

    @Autowired
    private JdbcTemplate jdbc;

    @LocalServerPort
    private int port;

    @Test
    void healthEndpointShouldReturnUp() throws Exception {

        var response = get("/actuator/health");

        assertEquals(200, response.statusCode());

        assertTrue(
            Pattern.compile("\"status\"\\s*:\\s*\"UP\"")
                .matcher(response.body())
                .find()
        );
    }

    @Test
    void environmentEndpointShouldNotBeExposed()
            throws Exception {

        assertEquals(
            404,
            get("/actuator/env").statusCode()
        );
    }

    @Test
    void flywayMigrationShouldBeApplied() {

        Long count = jdbc.queryForObject(
            """
            SELECT COUNT(*)
            FROM flyway_schema_history
            WHERE version = '1'
              AND success = true
            """,
            Long.class
        );

        assertEquals(1L, count.longValue());
    }

    @Test
    void duplicateServiceInSameEnvironmentShouldBeRejected() {

        String key = uniqueServiceKey();

        insertService(key, "PRODUCTION");

        assertSqlState(
            "23505",
            () -> insertService(key, "PRODUCTION")
        );
    }

    @Test
    void sameServiceKeyInDifferentEnvironmentsShouldBeAllowed() {

        String key = uniqueServiceKey();

        assertDoesNotThrow(() -> {
            insertService(key, "PRODUCTION");
            insertService(key, "STAGING");
        });
    }

    @Test
    void validDependencyShouldBeStored() {

        UUID consumer =
            insertService(uniqueServiceKey(), "PRODUCTION");

        UUID provider =
            insertService(uniqueServiceKey(), "PRODUCTION");

        int affectedRows =
            insertDependency(consumer, provider);

        assertEquals(1, affectedRows);
    }

    @Test
    void unknownDependencyProviderShouldBeRejected() {

        UUID consumer =
            insertService(uniqueServiceKey(), "PRODUCTION");

        assertSqlState(
            "23503",
            () -> insertDependency(
                consumer,
                UUID.randomUUID()
            )
        );
    }

    @Test
    void selfDependencyShouldBeRejected() {

        UUID service =
            insertService(uniqueServiceKey(), "PRODUCTION");

        assertSqlState(
            "23514",
            () -> insertDependency(service, service)
        );
    }

    private UUID insertService(
            String key,
            String environment
    ) {

        UUID id = UUID.randomUUID();

        jdbc.update(
            """
            INSERT INTO monitored_services (
                id,
                service_key,
                display_name,
                environment
            )
            VALUES (?, ?, ?, ?)
            """,
            id,
            key,
            key,
            environment
        );

        return id;
    }

    private int insertDependency(
            UUID consumer,
            UUID provider
    ) {

        return jdbc.update(
            """
            INSERT INTO service_dependencies (
                consumer_service_id,
                provider_service_id
            )
            VALUES (?, ?)
            """,
            consumer,
            provider
        );
    }

    private String uniqueServiceKey() {

        return "test-" + UUID.randomUUID();
    }

    private void assertSqlState(
            String expectedState,
            Executable operation
    ) {

        var exception = assertThrows(
            DataIntegrityViolationException.class,
            operation
        );

        SQLException cause = assertInstanceOf(
            SQLException.class,
            exception.getMostSpecificCause()
        );

        assertEquals(
            expectedState,
            cause.getSQLState()
        );
    }

    private HttpResponse<String> get(String path)
            throws Exception {

        HttpRequest request = HttpRequest.newBuilder()
            .uri(
                URI.create(
                    "http://127.0.0.1:" + port + path
                )
            )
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