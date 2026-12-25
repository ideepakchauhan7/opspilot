package com.opspilot.registry.persistence;

import static com.opspilot.support.TestProject.PROJECT_ID;

import com.opspilot.registry.domain.MonitoredService;
import com.opspilot.registry.domain.ServiceDependency;
import com.opspilot.registry.domain.ServiceEnvironment;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.hibernate.Hibernate;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
@org.springframework.test.context.jdbc.Sql("/project.sql")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "spring.jpa.properties.hibernate.generate_statistics=true",
        "spring.jpa.properties.hibernate.default_batch_fetch_size=0",
        "spring.jpa.properties.hibernate.cache.use_second_level_cache=false"
})
@Transactional
class ServiceDependencyRepositoryTest {

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17")
            .withDatabaseName("opspilot_dependency_test")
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
    private MonitoredServiceRepository serviceRepository;

    @Autowired
    private ServiceDependencyRepository dependencyRepository;

    @Autowired
    private ServiceDependencyWriter dependencyWriter;

    @PersistenceContext
    private EntityManager entityManager;

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    @Test
    void shouldPersistAndFindDependencyByCompositeId() {

        MonitoredService consumer = createService("checkout-service");

        MonitoredService provider = createService("payment-service");

        ServiceDependency dependency = connect(consumer, provider);

        flushAndClear();

        assertThat(
                dependencyRepository.findById(
                        dependency.getId()))
                .isPresent();

        assertThat(
                dependencyRepository.existsById(
                        dependency.getId()))
                .isTrue();
    }

    @Test
    void shouldFindDirectProvidersOfConsumer() {

        MonitoredService checkout = createService("checkout-service");

        MonitoredService payment = createService("payment-service");

        MonitoredService inventory = createService("inventory-service");

        MonitoredService auth = createService("auth-service");

        connect(checkout, payment);
        connect(checkout, inventory);
        connect(payment, auth);

        flushAndClear();

        List<ServiceDependency> dependencies = dependencyRepository
                .findDependenciesOfConsumer(
                        checkout.getId());

        assertThat(dependencies)
                .hasSize(2);

        assertThat(dependencies)
                .extracting(
                        dependency -> dependency.getProvider()
                                .getServiceKey())
                .containsExactlyInAnyOrder(
                        "payment-service",
                        "inventory-service");

        assertThat(dependencies)
                .allSatisfy(dependency -> {

                    assertThat(
                            Hibernate.isInitialized(
                                    dependency.getConsumer()))
                            .isTrue();

                    assertThat(
                            Hibernate.isInitialized(
                                    dependency.getProvider()))
                            .isTrue();
                });
    }

    @Test
    void shouldFindDirectConsumersOfProvider() {

        MonitoredService checkout = createService("checkout-service");

        MonitoredService order = createService("order-service");

        MonitoredService payment = createService("payment-service");

        MonitoredService auth = createService("auth-service");

        connect(checkout, payment);
        connect(order, payment);
        connect(payment, auth);

        flushAndClear();

        List<ServiceDependency> dependencies = dependencyRepository
                .findDependentsOfProvider(
                        payment.getId());

        assertThat(dependencies)
                .hasSize(2);

        assertThat(dependencies)
                .extracting(
                        dependency -> dependency.getConsumer()
                                .getServiceKey())
                .containsExactlyInAnyOrder(
                        "checkout-service",
                        "order-service");
    }

    @Test
    void shouldReturnEmptyListsForIsolatedService() {

        MonitoredService service = createService("isolated-service");

        flushAndClear();

        assertThat(
                dependencyRepository
                        .findDependenciesOfConsumer(
                                service.getId()))
                .isEmpty();

        assertThat(
                dependencyRepository
                        .findDependentsOfProvider(
                                service.getId()))
                .isEmpty();
    }

    @Test
    void shouldPreventNPlusOneQueriesUsingFetchJoin() {

        MonitoredService checkout = createService("checkout-service");

        connect(
                checkout,
                createService("payment-service"));

        connect(
                checkout,
                createService("inventory-service"));

        connect(
                checkout,
                createService("notification-service"));

        flushAndClear();

        Statistics statistics = entityManager
                .getEntityManagerFactory()
                .unwrap(SessionFactory.class)
                .getStatistics();

        // Baseline: ordinary JPQL without fetch joins.

        long baselineStart = statistics.getPrepareStatementCount();

        List<ServiceDependency> lazyDependencies = entityManager.createQuery("""
                SELECT d
                FROM ServiceDependency d
                WHERE d.id.consumerServiceId = :serviceId
                """, ServiceDependency.class)
                .setParameter(
                        "serviceId",
                        checkout.getId())
                .getResultList();

        for (ServiceDependency dependency : lazyDependencies) {

            assertThat(
                    dependency.getProvider()
                            .getDisplayName())
                    .isNotBlank();
        }

        long baselineStatements = statistics.getPrepareStatementCount()
                - baselineStart;

        entityManager.clear();

        // Optimized query: explicit fetch joins.

        long optimizedStart = statistics.getPrepareStatementCount();

        List<ServiceDependency> fetchedDependencies = dependencyRepository
                .findDependenciesOfConsumer(
                        checkout.getId());

        for (ServiceDependency dependency : fetchedDependencies) {

            assertThat(
                    dependency.getProvider()
                            .getDisplayName())
                    .isNotBlank();

            assertThat(
                    dependency.getConsumer()
                            .getDisplayName())
                    .isNotBlank();
        }

        long optimizedStatements = statistics.getPrepareStatementCount()
                - optimizedStart;

        assertThat(fetchedDependencies)
                .hasSize(3);

        assertThat(baselineStatements)
                .isEqualTo(4L);

        assertThat(optimizedStatements)
                .isEqualTo(1L);
    }

    @Test
    void shouldFindTransitiveImpact() {

        var auth = createService("auth-service");
        var payment = createService("payment-service");
        var checkout = createService("checkout-service");
        var storefront = createService("web-storefront");
        var unrelated = createService("reporting-service");

        connect(payment, auth);
        connect(checkout, payment);
        connect(storefront, checkout);

        flushAndClear();

        var impacted = dependencyRepository
                .findImpactedServices(auth.getId());

        assertThat(impacted)
                .extracting(MonitoredService::getServiceKey)
                .containsExactlyInAnyOrder(
                        "payment-service",
                        "checkout-service",
                        "web-storefront");
    }

    @Test
    @org.springframework.transaction.annotation.Transactional(timeout = 5)
    void shouldHandleCircularDependencies() {

        var serviceA = createService("service-a");
        var serviceB = createService("service-b");
        var serviceC = createService("service-c");

        connect(serviceA, serviceB);
        connect(serviceB, serviceC);
        connect(serviceC, serviceA);

        flushAndClear();

        var impacted = dependencyRepository
                .findImpactedServices(serviceA.getId());

        assertThat(impacted)
                .extracting(MonitoredService::getServiceKey)
                .containsExactlyInAnyOrder(
                        "service-b",
                        "service-c");
    }

    private MonitoredService createService(
            String serviceKey) {

        MonitoredService service = MonitoredService.register(
                serviceKey,
                serviceKey,
                ServiceEnvironment.PRODUCTION,
                NOW, PROJECT_ID);

        return serviceRepository.saveAndFlush(service);
    }

    private ServiceDependency connect(
            MonitoredService consumer,
            MonitoredService provider) {

        ServiceDependency dependency = ServiceDependency.connect(
                consumer,
                provider,
                NOW);

        dependencyWriter.insert(dependency);

        return dependency;
    }

    private void flushAndClear() {

        entityManager.flush();
        entityManager.clear();
    }
}