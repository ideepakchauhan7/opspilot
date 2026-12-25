package com.opspilot.registry.domain;

import static com.opspilot.support.TestProject.PROJECT_ID;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class ServiceRegistryDomainTest {

    private static final Instant NOW =
            Instant.parse("2026-01-01T10:00:00Z");

    @Test
    void shouldRegisterActiveService() {

        MonitoredService service =
            MonitoredService.register(
                "order-service",
                " Order Service ",
                ServiceEnvironment.PRODUCTION,
                NOW, PROJECT_ID
            );

        assertNotNull(service.getId());
        assertEquals("order-service", service.getServiceKey());
        assertEquals("Order Service", service.getDisplayName());
        assertEquals(ServiceStatus.ACTIVE, service.getStatus());

        assertEquals(NOW, service.getCreatedAt());
        assertEquals(NOW, service.getUpdatedAt());

        assertNull(service.getVersion());
    }

    @Test
    void shouldRejectInvalidServiceKey() {

        assertThrows(
            IllegalArgumentException.class,
            () -> MonitoredService.register(
                "Invalid Service Key",
                "Order Service",
                ServiceEnvironment.PRODUCTION,
                NOW, PROJECT_ID
            )
        );
    }

    @Test
    void shouldRejectBlankDisplayName() {

        assertThrows(
            IllegalArgumentException.class,
            () -> MonitoredService.register(
                "order-service",
                "   ",
                ServiceEnvironment.PRODUCTION,
                NOW, PROJECT_ID
            )
        );
    }

    @Test
    void shouldChangeStatusWithoutRepeatedStateUpdates() {

        MonitoredService service = service(
            "order-service",
            ServiceEnvironment.PRODUCTION
        );

        Instant deactivatedAt = NOW.plusSeconds(30);

        service.deactivate(deactivatedAt);

        assertFalse(service.isActive());

        service.deactivate(NOW.plusSeconds(60));

        assertEquals(
            deactivatedAt,
            service.getUpdatedAt()
        );

        service.activate(NOW.plusSeconds(90));

        assertTrue(service.isActive());
    }

    @Test
    void shouldCreateDirectionalDependency() {

        MonitoredService consumer = service(
            "order-service",
            ServiceEnvironment.PRODUCTION
        );

        MonitoredService provider = service(
            "payment-service",
            ServiceEnvironment.PRODUCTION
        );

        ServiceDependency dependency =
            ServiceDependency.connect(
                consumer,
                provider,
                NOW
            );

        assertEquals(
            new ServiceDependencyId(
                consumer.getId(),
                provider.getId()
            ),
            dependency.getId()
        );

        assertSame(consumer, dependency.getConsumer());

        assertSame(provider, dependency.getProvider());
    }

    @Test
    void shouldRejectSelfDependency() {

        MonitoredService service = service(
            "order-service",
            ServiceEnvironment.PRODUCTION
        );

        assertThrows(
            IllegalArgumentException.class,
            () -> ServiceDependency.connect(
                service,
                service,
                NOW
            )
        );
    }

    @Test
    void shouldRejectCrossEnvironmentDependency() {

        MonitoredService consumer = service(
            "order-service",
            ServiceEnvironment.PRODUCTION
        );

        MonitoredService provider = service(
            "payment-service",
            ServiceEnvironment.STAGING
        );

        assertThrows(
            IllegalArgumentException.class,
            () -> ServiceDependency.connect(
                consumer,
                provider,
                NOW
            )
        );
    }

    @Test
    void shouldRejectInactiveProvider() {

        MonitoredService consumer = service(
            "order-service",
            ServiceEnvironment.PRODUCTION
        );

        MonitoredService provider = service(
            "payment-service",
            ServiceEnvironment.PRODUCTION
        );

        provider.deactivate(NOW.plusSeconds(10));

        assertThrows(
            IllegalArgumentException.class,
            () -> ServiceDependency.connect(
                consumer,
                provider,
                NOW.plusSeconds(20)
            )
        );
    }

    private MonitoredService service(
            String key,
            ServiceEnvironment environment
    ) {

        return MonitoredService.register(
            key,
            key,
            environment,
            NOW, PROJECT_ID
        );
    }
}