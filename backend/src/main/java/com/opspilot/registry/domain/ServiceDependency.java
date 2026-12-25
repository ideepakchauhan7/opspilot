package com.opspilot.registry.domain;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "service_dependencies")
public class ServiceDependency {

    @EmbeddedId
    private ServiceDependencyId id;

    @MapsId("consumerServiceId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
        name = "consumer_service_id",
        nullable = false
    )
    private MonitoredService consumer;

    @MapsId("providerServiceId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
        name = "provider_service_id",
        nullable = false
    )
    private MonitoredService provider;

    @Column(
        name = "created_at",
        nullable = false,
        updatable = false
    )
    private Instant createdAt;

    protected ServiceDependency() {
        // Required by JPA.
    }

    public static ServiceDependency connect(
            MonitoredService consumer,
            MonitoredService provider,
            Instant now
    ) {

        Objects.requireNonNull(
            consumer,
            "Consumer service is required"
        );

        Objects.requireNonNull(
            provider,
            "Provider service is required"
        );

        Objects.requireNonNull(
            now,
            "Timestamp is required"
        );

        if (!consumer.getProjectId().equals(provider.getProjectId())) {
            throw new IllegalArgumentException("Services must belong to the same project");
        }

        if (consumer.getId().equals(provider.getId())) {

            throw new IllegalArgumentException(
                "A service cannot depend on itself"
            );
        }

        if (!consumer.isActive() || !provider.isActive()) {

            throw new IllegalArgumentException(
                "Both services must be active"
            );
        }

        if (consumer.getEnvironment()
                != provider.getEnvironment()) {

            throw new IllegalArgumentException(
                "Services must belong to the same environment"
            );
        }

        ServiceDependency dependency =
                new ServiceDependency();

        dependency.id = new ServiceDependencyId(
                consumer.getId(),
                provider.getId()
        );

        dependency.consumer = consumer;

        dependency.provider = provider;

        dependency.createdAt = now;

        return dependency;
    }

    public ServiceDependencyId getId() {
        return id;
    }

    public MonitoredService getConsumer() {
        return consumer;
    }

    public MonitoredService getProvider() {
        return provider;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
