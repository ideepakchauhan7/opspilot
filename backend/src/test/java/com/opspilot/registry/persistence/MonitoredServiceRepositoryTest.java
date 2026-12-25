package com.opspilot.registry.persistence;

import static com.opspilot.support.TestProject.PROJECT_ID;

import com.opspilot.registry.domain.MonitoredService;
import com.opspilot.registry.domain.ServiceEnvironment;
import com.opspilot.registry.domain.ServiceStatus;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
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
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.NONE
)
@Transactional
class MonitoredServiceRepositoryTest {

    @Container
    static final PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17")
                    .withDatabaseName("opspilot_test")
                    .withUsername("opspilot")
                    .withPassword("opspilot_test");

    @DynamicPropertySource
    static void configureDatabase(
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
    private MonitoredServiceRepository repository;

    @PersistenceContext
    private EntityManager entityManager;

    private static final Instant NOW =
            Instant.parse("2026-01-01T10:00:00Z");

    @Test
    void shouldPersistAndFindServiceByKeyAndEnvironment() {

        MonitoredService service = createService(
                "payment-service",
                ServiceEnvironment.PRODUCTION
        );

        MonitoredService saved =
                repository.saveAndFlush(service);

        entityManager.clear();

        var result =
                repository.findByServiceKeyAndEnvironment(
                        "payment-service",
                        ServiceEnvironment.PRODUCTION
                );

        assertThat(result).isPresent();

        assertThat(result.orElseThrow().getId())
                .isEqualTo(saved.getId());

        assertThat(result.orElseThrow().getVersion())
                .isEqualTo(0L);
    }

    @Test
    void shouldReturnEmptyForDifferentEnvironment() {

        repository.saveAndFlush(
                createService(
                        "order-service",
                        ServiceEnvironment.PRODUCTION
                )
        );

        entityManager.clear();

        assertThat(
                repository.findByServiceKeyAndEnvironment(
                        "order-service",
                        ServiceEnvironment.STAGING
                )
        ).isEmpty();

        assertThat(
                repository.existsByServiceKeyAndEnvironment(
                        "order-service",
                        ServiceEnvironment.PRODUCTION
                )
        ).isTrue();

        assertThat(
                repository.existsByServiceKeyAndEnvironment(
                        "order-service",
                        ServiceEnvironment.STAGING
                )
        ).isFalse();
    }

    @Test
    void shouldFilterAndPaginateMatchingServices() {

        MonitoredService inactive = createService(
                "payment-d",
                ServiceEnvironment.STAGING
        );

        inactive.deactivate(NOW.plusSeconds(1));

        repository.saveAllAndFlush(List.of(
                createService(
                        "payment-a",
                        ServiceEnvironment.STAGING
                ),
                createService(
                        "payment-b",
                        ServiceEnvironment.STAGING
                ),
                createService(
                        "payment-c",
                        ServiceEnvironment.STAGING
                ),
                createService(
                        "payment-a",
                        ServiceEnvironment.PRODUCTION
                ),
                createService(
                        "notification-service",
                        ServiceEnvironment.STAGING
                ),
                inactive
        ));

        entityManager.clear();

        Sort sort = Sort.by("serviceKey").ascending()
                .and(Sort.by("id").ascending());

        Page<MonitoredService> firstPage =
                repository
                .findByProjectIdAndEnvironmentAndStatusAndServiceKeyStartingWith(
                        PROJECT_ID,
                        ServiceEnvironment.STAGING,
                        ServiceStatus.ACTIVE,
                        "payment-",
                        PageRequest.of(0, 2, sort)
                );

        assertThat(firstPage.getTotalElements())
                .isEqualTo(3);

        assertThat(firstPage.getTotalPages())
                .isEqualTo(2);

        assertThat(firstPage.getContent())
                .extracting(MonitoredService::getServiceKey)
                .containsExactly("payment-a", "payment-b");

        Page<MonitoredService> secondPage =
                repository
                .findByProjectIdAndEnvironmentAndStatusAndServiceKeyStartingWith(
                        PROJECT_ID,
                        ServiceEnvironment.STAGING,
                        ServiceStatus.ACTIVE,
                        "payment-",
                        PageRequest.of(1, 2, sort)
                );

        assertThat(secondPage.getContent())
                .extracting(MonitoredService::getServiceKey)
                .containsExactly("payment-c");

        assertThat(secondPage.hasNext()).isFalse();
    }

    private MonitoredService createService(
            String serviceKey,
            ServiceEnvironment environment
    ) {
        return MonitoredService.register(
                serviceKey,
                serviceKey,
                environment,
                NOW, PROJECT_ID
        );
    }
}