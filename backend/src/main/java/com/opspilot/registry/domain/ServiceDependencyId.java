package com.opspilot.registry.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

@Embeddable
public class ServiceDependencyId implements Serializable {

    private static final long serialVersionUID = 1L;

    @Column(name = "consumer_service_id", nullable = false)
    private UUID consumerServiceId;

    @Column(name = "provider_service_id", nullable = false)
    private UUID providerServiceId;

    protected ServiceDependencyId() {
        // Required for persistence.
    }

    public ServiceDependencyId(
            UUID consumerServiceId,
            UUID providerServiceId
    ) {

        this.consumerServiceId =
                Objects.requireNonNull(consumerServiceId);

        this.providerServiceId =
                Objects.requireNonNull(providerServiceId);
    }

    public UUID getConsumerServiceId() {
        return consumerServiceId;
    }

    public UUID getProviderServiceId() {
        return providerServiceId;
    }

    @Override
    public boolean equals(Object other) {

        if (this == other) {
            return true;
        }

        if (!(other instanceof ServiceDependencyId that)) {
            return false;
        }

        return Objects.equals(
                    consumerServiceId,
                    that.consumerServiceId
               )
               &&
               Objects.equals(
                    providerServiceId,
                    that.providerServiceId
               );
    }

    @Override
    public int hashCode() {

        return Objects.hash(
                consumerServiceId,
                providerServiceId
        );
    }
}