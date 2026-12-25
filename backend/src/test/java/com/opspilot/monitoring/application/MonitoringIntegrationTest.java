package com.opspilot.monitoring.application;

import static com.opspilot.support.TestProject.PROJECT_ID;

import com.opspilot.incident.persistence.IncidentRepository;

import com.opspilot.monitoring.domain.HealthMonitor;
import com.opspilot.monitoring.domain.HealthObservation;

import com.opspilot.registry.application.RegistryService;
import com.opspilot.registry.application.RegistryModels.RegisterService;
import com.opspilot.registry.domain.ServiceEnvironment;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import com.opspilot.incident.application.IncidentService;

import com.opspilot.incident.application.IncidentModels.CreateIncident;

import com.opspilot.incident.application.IncidentModels.ResolveIncident;

import com.opspilot.incident.domain.IncidentSeverity;

import com.opspilot.investigation.application.InvestigationContextService;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
@org.springframework.test.context.jdbc.Sql("/project.sql")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
                "opspilot.monitoring.enabled=false",
                "opspilot.monitoring.failure-threshold=3",
                "opspilot.monitoring.recovery-threshold=2"
})
class MonitoringIntegrationTest {

        @Container
        static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17")
                        .withDatabaseName("opspilot_monitoring_test")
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

        @Autowired
        private IncidentService incidentService;

        @Autowired
        private InvestigationContextService contextService;
        @Autowired
        private MonitoringService monitoringService;

        @Autowired
        private RegistryService registryService;

        @Autowired
        private IncidentRepository incidentRepository;

        private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

        @Test
        void shouldCreateOneIncidentPerOutageEpisode() {

                UUID serviceId = registerService();

                monitoringService.record(serviceId, failure(1));

                monitoringService.record(serviceId, failure(2));

                assertThat(incidentCount(serviceId))
                                .isZero();

                monitoringService.record(serviceId, failure(3));

                var down = monitoringService.getHealth(serviceId);

                assertThat(down.status())
                                .isEqualTo(
                                                HealthMonitor.HealthStatus.DOWN);

                assertThat(down.lastIncidentId()).isNotNull();

                UUID firstIncidentId = down.lastIncidentId();

                monitoringService.record(serviceId, failure(4));

                monitoringService.record(serviceId, failure(5));

                assertThat(incidentCount(serviceId))
                                .isEqualTo(1);

                monitoringService.record(serviceId, success(6));

                monitoringService.record(serviceId, success(7));

                var recovered = monitoringService.getHealth(serviceId);

                assertThat(recovered.status())
                                .isEqualTo(
                                                HealthMonitor.HealthStatus.UP);

                assertThat(recovered.lastRecoveredAt())
                                .isNotNull();

                monitoringService.record(serviceId, failure(8));

                monitoringService.record(serviceId, failure(9));

                monitoringService.record(serviceId, failure(10));

                var secondOutage = monitoringService.getHealth(serviceId);

                assertThat(secondOutage.lastIncidentId())
                                .isNotEqualTo(firstIncidentId);

                assertThat(incidentCount(serviceId))
                                .isEqualTo(2);
        }

        @Test
        void shouldPreventConcurrentDuplicateIncidents()
                        throws Exception {

                UUID serviceId = registerService();

                monitoringService.record(serviceId, failure(1));

                monitoringService.record(serviceId, failure(2));

                try (var executor = Executors.newFixedThreadPool(2)) {

                        var first = executor.submit(() -> monitoringService.record(
                                        serviceId,
                                        failure(3)));

                        var second = executor.submit(() -> monitoringService.record(
                                        serviceId,
                                        failure(4)));

                        first.get();
                        second.get();
                }

                assertThat(incidentCount(serviceId))
                                .isEqualTo(1);

                assertThat(
                                monitoringService.getHealth(serviceId)
                                                .status())
                                .isEqualTo(
                                                HealthMonitor.HealthStatus.DOWN);
        }

        @Test
        void shouldBuildEvidenceFromExistingBusinessModules() {

                UUID rootId = registerService();

                UUID upstreamId = registerService();

                UUID downstreamId = registerService();

                registryService.connect(rootId, upstreamId);

                registryService.connect(downstreamId, rootId);

                var previousIncident = incidentService.create(
                                new CreateIncident(
                                                rootId,
                                                "Previous incident",
                                                "Previous availability issue",
                                                IncidentSeverity.SEV2));

                UUID previousId = previousIncident.incident().id();

                incidentService.acknowledge(previousId);

                incidentService.resolve(
                                previousId,
                                new ResolveIncident("Restored connectivity"));

                monitoringService.record(rootId, failure(1));

                var current = incidentService.create(
                                new CreateIncident(
                                                rootId,
                                                "New availability incident",
                                                "Synthetic incident description",
                                                IncidentSeverity.SEV2));

                var context = contextService.build(
                                current.incident().id());

                assertThat(context.evidence())
                                .extracting(evidence -> evidence.kind())
                                .contains(
                                                "INCIDENT",
                                                "HEALTH",
                                                "UPSTREAM",
                                                "IMPACT",
                                                "HISTORY");

                assertThat(context.evidence())
                                .extracting(evidence -> evidence.id())
                                .doesNotHaveDuplicates();

                assertThat(context.evidence())
                                .anySatisfy(evidence -> {

                                        assertThat(evidence.kind())
                                                        .isEqualTo("HISTORY");

                                        assertThat(evidence.text())
                                                        .contains(previousId.toString());

                                        // Free-text transmission is disabled by default.

                                        assertThat(evidence.text())
                                                        .doesNotContain("Restored connectivity");
                                });
        }

        private UUID registerService() {

                String key = "monitor-" + UUID.randomUUID();

                return registryService.register(PROJECT_ID,
                                new RegisterService(
                                                key,
                                                key,
                                                ServiceEnvironment.PRODUCTION))
                                .id();
        }

        private long incidentCount(UUID serviceId) {

                return incidentRepository.findAll()
                                .stream()
                                .filter(incident -> incident.getRootServiceId()
                                                .equals(serviceId))
                                .count();
        }

        private HealthObservation failure(long second) {

                return new HealthObservation(
                                NOW.plusSeconds(second),
                                HealthObservation.Outcome.HTTP_ERROR,
                                503,
                                10);
        }

        private HealthObservation success(long second) {

                return new HealthObservation(
                                NOW.plusSeconds(second),
                                HealthObservation.Outcome.SUCCESS,
                                200,
                                10);
        }
}