package com.opspilot;

import static com.opspilot.support.TestProject.PROJECT_ID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.actuate.endpoint.web.WebMvcEndpointHandlerMapping;
import org.springframework.context.ApplicationContext;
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

import com.opspilot.registry.domain.MonitoredService;
import com.opspilot.registry.domain.ServiceDependency;
import com.opspilot.registry.domain.ServiceEnvironment;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.OptimisticLockException;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
@org.springframework.test.context.jdbc.Sql("/project.sql")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "server.address=127.0.0.1")
class OpsPilotApplicationTest {

        @PersistenceContext
        private EntityManager entityManager;

        @Autowired
        private PlatformTransactionManager transactionManager;

        private static final Instant ENTITY_TEST_TIME = Instant.parse("2026-01-01T10:00:00Z");

        @Container
        static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17")
                        .withDatabaseName("opspilot_test")
                        .withUsername("test")
                        .withPassword("test");

        @DynamicPropertySource
        static void databaseProperties(
                        DynamicPropertyRegistry registry) {

                registry.add(
                                "spring.datasource.url",
                                postgres::getJdbcUrl);

                registry.add(
                                "spring.datasource.username",
                                postgres::getUsername);

                registry.add(
                                "spring.datasource.password",
                                postgres::getPassword);
        }

        @Autowired
        private JdbcTemplate jdbc;

        @Autowired
        private ApplicationContext applicationContext;

        @LocalServerPort
        private int port;

        @LocalManagementPort
        private int managementPort;

        @Test
        void healthEndpointShouldReturnUp() throws Exception {

                var response = get(managementPort, "/actuator/health");

                assertEquals(200, response.statusCode());

                assertTrue(
                                Pattern.compile("\"status\"\\s*:\\s*\"UP\"")
                                                .matcher(response.body())
                                                .find());
        }

        @Test
        void environmentEndpointShouldNotBeExposedOnApplicationPort()
                        throws Exception {

                assertNotEquals(port, managementPort);
                assertTrue(applicationContext.getBeansOfType(WebMvcEndpointHandlerMapping.class).isEmpty());
                assertEquals(
                                401,
                                get(port, "/actuator/env").statusCode());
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
                                Long.class);

                assertEquals(1L, count.longValue());
        }

        @Test
        void duplicateServiceInSameEnvironmentShouldBeRejected() {

                String key = uniqueServiceKey();

                insertService(key, "PRODUCTION");

                assertSqlState(
                                "23505",
                                () -> insertService(key, "PRODUCTION"));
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

                UUID consumer = insertService(uniqueServiceKey(), "PRODUCTION");

                UUID provider = insertService(uniqueServiceKey(), "PRODUCTION");

                int affectedRows = insertDependency(consumer, provider);

                assertEquals(1, affectedRows);
        }

        @Test
        void unknownDependencyProviderShouldBeRejected() {

                UUID consumer = insertService(uniqueServiceKey(), "PRODUCTION");

                assertSqlState(
                                "23503",
                                () -> insertDependency(
                                                consumer,
                                                UUID.randomUUID()));
        }

        @Test
        void selfDependencyShouldBeRejected() {

                UUID service = insertService(uniqueServiceKey(), "PRODUCTION");

                assertSqlState(
                                "23514",
                                () -> insertDependency(service, service));
        }

        @Test
        void shouldPersistAndLoadManagedEntity() {

                inTransaction(() -> {

                        MonitoredService service = newTestService();

                        assertFalse(entityManager.contains(service));

                        entityManager.persist(service);

                        assertTrue(entityManager.contains(service));

                        entityManager.flush();

                        assertEquals(
                                        0L,
                                        service.getVersion().longValue());

                        MonitoredService cached = entityManager.find(
                                        MonitoredService.class,
                                        service.getId());

                        assertSame(service, cached);

                        entityManager.clear();

                        assertFalse(entityManager.contains(service));

                        MonitoredService reloaded = entityManager.find(
                                        MonitoredService.class,
                                        service.getId());

                        assertNotSame(service, reloaded);

                        assertEquals(
                                        service.getId(),
                                        reloaded.getId());

                        assertEquals(
                                        service.getDisplayName(),
                                        reloaded.getDisplayName());

                        return null;
                });
        }

        @Test
        void shouldPersistChangesThroughDirtyChecking() {

                UUID id = persistTestService();

                inTransaction(() -> {

                        MonitoredService service = entityManager.find(
                                        MonitoredService.class,
                                        id);

                        service.rename(
                                        "Renamed service",
                                        ENTITY_TEST_TIME.plusSeconds(60));

                        // Intentionally no persist(), merge() or save().

                        return null;
                });

                MonitoredService updated = inTransaction(
                                () -> entityManager.find(
                                                MonitoredService.class,
                                                id));

                assertEquals(
                                "Renamed service",
                                updated.getDisplayName());

                assertEquals(
                                1L,
                                updated.getVersion().longValue());
        }

        @Test
        void shouldRejectStaleEntityUpdate() {

                UUID id = persistTestService();

                MonitoredService stale = inTransaction(
                                () -> entityManager.find(
                                                MonitoredService.class,
                                                id));

                inTransaction(() -> {

                        MonitoredService current = entityManager.find(
                                        MonitoredService.class,
                                        id);

                        current.rename(
                                        "First successful update",
                                        ENTITY_TEST_TIME.plusSeconds(30));

                        return null;
                });

                stale.rename(
                                "Conflicting stale update",
                                ENTITY_TEST_TIME.plusSeconds(60));

                assertThrows(
                                OptimisticLockException.class,
                                () -> inTransaction(() -> {

                                        entityManager.merge(stale);

                                        entityManager.flush();

                                        return null;
                                }));

                MonitoredService verified = inTransaction(
                                () -> entityManager.find(
                                                MonitoredService.class,
                                                id));

                assertEquals(
                                "First successful update",
                                verified.getDisplayName());

                assertEquals(
                                1L,
                                verified.getVersion().longValue());
        }

        @Test
        void shouldPersistCompositeDependencyRelationship() {

                inTransaction(() -> {

                        MonitoredService consumer = newTestService();

                        MonitoredService provider = newTestService();

                        entityManager.persist(consumer);
                        entityManager.persist(provider);

                        ServiceDependency dependency = ServiceDependency.connect(
                                        consumer,
                                        provider,
                                        ENTITY_TEST_TIME);

                        entityManager.persist(dependency);

                        entityManager.flush();

                        var dependencyId = dependency.getId();

                        entityManager.clear();

                        ServiceDependency reloaded = entityManager.find(
                                        ServiceDependency.class,
                                        dependencyId);

                        assertNotNull(reloaded);

                        assertEquals(
                                        consumer.getId(),
                                        reloaded.getConsumer().getId());

                        assertEquals(
                                        provider.getId(),
                                        reloaded.getProvider().getId());

                        assertEquals(
                                        dependencyId,
                                        reloaded.getId());

                        assertEquals(
                                        provider.getDisplayName(),
                                        reloaded.getProvider().getDisplayName());

                        return null;
                });
        }

        private UUID insertService(
                        String key,
                        String environment) {

                UUID id = UUID.randomUUID();

                jdbc.update(
                                """
                                                INSERT INTO monitored_services (
                                                    project_id,
                                                    id,
                                                    service_key,
                                                    display_name,
                                                    environment
                                                )
                                                VALUES (?, ?, ?, ?, ?)
                                                """,
                                PROJECT_ID,
                                id,
                                key,
                                key,
                                environment);

                return id;
        }

        private int insertDependency(
                        UUID consumer,
                        UUID provider) {

                return jdbc.update(
                                """
                                                INSERT INTO service_dependencies (
                                                    consumer_service_id,
                                                    provider_service_id
                                                )
                                                VALUES (?, ?)
                                                """,
                                consumer,
                                provider);
        }

        private String uniqueServiceKey() {

                return "test-" + UUID.randomUUID();
        }

        private void assertSqlState(
                        String expectedState,
                        Executable operation) {

                var exception = assertThrows(
                                DataIntegrityViolationException.class,
                                operation);

                SQLException cause = assertInstanceOf(
                                SQLException.class,
                                exception.getMostSpecificCause());

                assertEquals(
                                expectedState,
                                cause.getSQLState());
        }

        private HttpResponse<String> get(int port, String path)
                        throws Exception {

                HttpRequest request = HttpRequest.newBuilder()
                                .uri(
                                                URI.create(
                                                                "http://127.0.0.1:" + port + path))
                                .timeout(Duration.ofSeconds(5))
                                .GET()
                                .build();

                try (HttpClient client = HttpClient.newBuilder()
                                .connectTimeout(Duration.ofSeconds(2))
                                .build()) {

                        return client.send(
                                        request,
                                        HttpResponse.BodyHandlers.ofString());
                }
        }

        private <T> T inTransaction(Supplier<T> operation) {

                TransactionTemplate transaction = new TransactionTemplate(transactionManager);

                return transaction.execute(
                                status -> operation.get());
        }

        private MonitoredService newTestService() {

                String key = uniqueServiceKey();

                return MonitoredService.register(
                                key,
                                key,
                                ServiceEnvironment.PRODUCTION,
                                ENTITY_TEST_TIME, PROJECT_ID);
        }

        private UUID persistTestService() {

                return inTransaction(() -> {

                        MonitoredService service = newTestService();

                        entityManager.persist(service);

                        return service.getId();
                });
        }
}
