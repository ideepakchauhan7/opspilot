package com.opspilot.incident.api;

import static com.opspilot.support.TestProject.PROJECT_ID;

import com.opspilot.incident.domain.IncidentSeverity;
import com.opspilot.incident.domain.IncidentStatus;

import com.opspilot.registry.application.RegistryService;
import com.opspilot.registry.application.RegistryModels.RegisterService;
import com.opspilot.registry.domain.ServiceEnvironment;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.Map;
import java.util.UUID;

import static com.opspilot.incident.application.IncidentModels.*;
import static org.assertj.core.api.Assertions.*;

import com.opspilot.support.TestJwtConfiguration;

import org.springframework.context.annotation.Import;

@Testcontainers
@org.springframework.test.context.jdbc.Sql("/project.sql")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestJwtConfiguration.class)
class IncidentIntegrationTest {

        @Container
        static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17")
                        .withDatabaseName("opspilot_incident_test")
                        .withUsername("opspilot")
                        .withPassword("opspilot_test");

        @DynamicPropertySource
        static void configureDatabase(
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

        @LocalServerPort
        private int port;

        @Autowired
        private RegistryService registryService;

        @Autowired
        private org.springframework.jdbc.core.simple.JdbcClient jdbc;

        private RestClient client;

        @BeforeEach
        void setUp() {
                jdbc.sql("""
                        INSERT INTO app_identities(id, issuer, subject)
                        VALUES ('00000000-0000-0000-0000-000000000003', 'https://opspilot-test.invalid', 'test-user')
                        ON CONFLICT DO NOTHING
                        """).update();
                jdbc.sql("""
                        INSERT INTO workspace_memberships(workspace_id, identity_id, role)
                        VALUES ('00000000-0000-0000-0000-000000000001',
                                '00000000-0000-0000-0000-000000000003', 'ADMIN')
                        ON CONFLICT DO NOTHING
                        """).update();

                client = RestClient.builder()
                                .defaultHeader("X-OpsPilot-Project", PROJECT_ID.toString())
                                .baseUrl(
                                                "http://localhost:" + port
                                                                + "/api/v1/incidents")
                                .defaultHeader(
                                                "Authorization",

                                                "Bearer " + TestJwtConfiguration.token(
                                                                "opspilot-admin"))
                                .build();
        }

        @Test
        void shouldCreateIncidentAndPreserveImpactSnapshot() {

                UUID rootId = registerService("auth");

                UUID paymentId = registerService("payment");

                registryService.connect(paymentId, rootId);

                IncidentDetail created = createIncident(rootId);

                assertThat(created.incident().status())
                                .isEqualTo(IncidentStatus.OPEN);

                assertThat(created.impactedServiceIds())
                                .containsExactly(paymentId);

                UUID checkoutId = registerService("checkout");

                registryService.connect(checkoutId, paymentId);

                IncidentDetail retrieved = client.get()
                                .uri("/{id}", created.incident().id())
                                .retrieve()
                                .body(IncidentDetail.class);

                assertThat(retrieved).isNotNull();

                assertThat(retrieved.impactedServiceIds())
                                .containsExactly(paymentId);

                assertThat(retrieved.impactedCount())
                                .isEqualTo(1);
        }

        @Test
        void shouldCompleteLifecycleAndFilterResolvedIncidents() {

                UUID serviceId = registerService("database");

                IncidentDetail created = createIncident(serviceId);

                UUID incidentId = created.incident().id();

                IncidentDetail acknowledged = client.patch()
                                .uri("/{id}/acknowledge", incidentId)
                                .retrieve()
                                .body(IncidentDetail.class);

                assertThat(acknowledged).isNotNull();

                assertThat(acknowledged.incident().status())
                                .isEqualTo(IncidentStatus.ACKNOWLEDGED);

                assertThat(acknowledged.incident().version())
                                .isGreaterThan(created.incident().version());

                IncidentDetail resolved = client.patch()
                                .uri("/{id}/resolve", incidentId)
                                .body(new ResolveIncident(
                                                "Restarted database connection pool"))
                                .retrieve()
                                .body(IncidentDetail.class);

                assertThat(resolved).isNotNull();

                assertThat(resolved.incident().status())
                                .isEqualTo(IncidentStatus.RESOLVED);

                assertThat(resolved.incident().resolvedAt())
                                .isNotNull();

                IncidentPage page = client.get()
                                .uri(
                                                "?status=RESOLVED&severity=SEV1&size=100")
                                .retrieve()
                                .body(IncidentPage.class);

                assertThat(page).isNotNull();

                assertThat(page.content())
                                .extracting(IncidentSummary::id)
                                .contains(incidentId);
        }

        @Test
        void shouldRejectInvalidRequestsAndTransitions() {

                assertThatThrownBy(() -> client.post()
                                .body(Map.of("title", "Incomplete request"))
                                .retrieve()
                                .toBodilessEntity()).isInstanceOfSatisfying(
                                                HttpClientErrorException.class,
                                                exception -> assertThat(
                                                                exception.getStatusCode())
                                                                .isEqualTo(HttpStatus.BAD_REQUEST));

                assertThatThrownBy(() -> createIncident(
                                UUID.randomUUID())).isInstanceOfSatisfying(
                                                HttpClientErrorException.class,
                                                exception -> assertThat(
                                                                exception.getStatusCode())
                                                                .isEqualTo(HttpStatus.NOT_FOUND));

                UUID rootId = registerService("notification");

                IncidentDetail created = createIncident(rootId);

                assertThatThrownBy(() -> client.patch()
                                .uri(
                                                "/{id}/resolve",
                                                created.incident().id())
                                .body(new ResolveIncident("Fixed"))
                                .retrieve()
                                .toBodilessEntity()).isInstanceOfSatisfying(
                                                HttpClientErrorException.class,
                                                exception -> assertThat(
                                                                exception.getStatusCode())
                                                                .isEqualTo(HttpStatus.CONFLICT));
        }

        @Test
        void shouldRejectUnauthenticatedRequest() {

                var anonymous = RestClient.create(
                                "http://localhost:" + port
                                                + "/api/v1/incidents");

                assertThatThrownBy(() -> anonymous.get()
                                .retrieve()
                                .toBodilessEntity()).isInstanceOfSatisfying(

                                                HttpClientErrorException.class,

                                                exception -> assertThat(
                                                                exception.getStatusCode())
                                                                .isEqualTo(HttpStatus.UNAUTHORIZED));
        }

        @Test
        void shouldAllowViewerToReadIncidents() {

                var viewer = RestClient.builder()
                                .defaultHeader("X-OpsPilot-Project", PROJECT_ID.toString())
                                .baseUrl(
                                                "http://localhost:" + port
                                                                + "/api/v1/incidents")
                                .defaultHeader(
                                                "Authorization",
                                                "Bearer " + TestJwtConfiguration.token(
                                                                "opspilot-viewer"))
                                .build();

                var response = viewer.get()
                                .retrieve()
                                .toBodilessEntity();

                assertThat(response.getStatusCode())
                                .isEqualTo(HttpStatus.OK);
        }

        @Test
        void shouldPreventViewerFromCreatingIncident() {

                var viewer = RestClient.builder()
                                .defaultHeader("X-OpsPilot-Project", PROJECT_ID.toString())
                                .baseUrl(
                                                "http://localhost:" + port
                                                                + "/api/v1/incidents")
                                .defaultHeader(
                                                "Authorization",
                                                "Bearer " + TestJwtConfiguration.token(
                                                                "opspilot-viewer"))
                                .build();

                assertThatThrownBy(() -> viewer.post()
                                .body(Map.of("title", "Unauthorized"))
                                .retrieve()
                                .toBodilessEntity()).isInstanceOfSatisfying(

                                                HttpClientErrorException.class,

                                                exception -> assertThat(
                                                                exception.getStatusCode())
                                                                .isEqualTo(HttpStatus.FORBIDDEN));
        }

        @Test
        void shouldAllowEngineerToCreateIncident() {

                UUID serviceId = registerService("security-test");

                var engineer = RestClient.builder()
                                .defaultHeader("X-OpsPilot-Project", PROJECT_ID.toString())
                                .baseUrl(
                                                "http://localhost:" + port
                                                                + "/api/v1/incidents")
                                .defaultHeader(
                                                "Authorization",
                                                "Bearer " + TestJwtConfiguration.token(
                                                                "opspilot-engineer"))
                                .build();

                var response = engineer.post()
                                .body(new CreateIncident(
                                                serviceId,
                                                "Engineer incident",
                                                "Authorized incident creation",
                                                IncidentSeverity.SEV2))
                                .retrieve()
                                .toEntity(IncidentDetail.class);

                assertThat(response.getStatusCode())
                                .isEqualTo(HttpStatus.CREATED);
        }

        @Test
        void shouldRejectTokenIssuedForDifferentAudience() {

                var invalidClient = RestClient.builder()
                                .defaultHeader("X-OpsPilot-Project", PROJECT_ID.toString())
                                .baseUrl(
                                                "http://localhost:" + port
                                                                + "/api/v1/incidents")
                                .defaultHeader(
                                                "Authorization",
                                                "Bearer " + TestJwtConfiguration.token(
                                                                "opspilot-admin",
                                                                "another-api"))
                                .build();

                assertThatThrownBy(() -> invalidClient.get()
                                .retrieve()
                                .toBodilessEntity()).isInstanceOfSatisfying(

                                                HttpClientErrorException.class,

                                                exception -> assertThat(
                                                                exception.getStatusCode())
                                                                .isEqualTo(HttpStatus.UNAUTHORIZED));
        }

        private UUID registerService(String prefix) {

                String serviceKey = prefix + "-" + UUID.randomUUID();

                return registryService.register(PROJECT_ID,
                                new RegisterService(
                                                serviceKey,
                                                serviceKey,
                                                ServiceEnvironment.PRODUCTION))
                                .id();
        }

        private IncidentDetail createIncident(UUID rootId) {

                IncidentDetail result = client.post()
                                .body(new CreateIncident(
                                                rootId,
                                                "Service unavailable",
                                                "Service failed its availability check",
                                                IncidentSeverity.SEV1))
                                .retrieve()
                                .body(IncidentDetail.class);

                assertThat(result).isNotNull();

                return result;
        }
}