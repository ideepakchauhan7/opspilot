package com.opspilot.registry.persistence;

import com.opspilot.registry.domain.MonitoredService;

import org.springframework.data.domain.Pageable;

import com.opspilot.registry.domain.ServiceDependency;
import com.opspilot.registry.domain.ServiceDependencyId;

import org.springframework.data.repository.Repository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ServiceDependencyRepository
                extends Repository<ServiceDependency, ServiceDependencyId> {

        Optional<ServiceDependency> findById(
                        ServiceDependencyId id);

        boolean existsById(
                        ServiceDependencyId id);

        @Query("""
                        SELECT d
                        FROM ServiceDependency d
                        JOIN FETCH d.consumer
                        JOIN FETCH d.provider
                        WHERE d.id.consumerServiceId = :serviceId
                        ORDER BY d.id.providerServiceId
                        """)
        List<ServiceDependency> findDependenciesOfConsumer(
                        @Param("serviceId") UUID serviceId);

        @Query("""
                        SELECT d
                        FROM ServiceDependency d
                        JOIN FETCH d.consumer
                        JOIN FETCH d.provider
                        WHERE d.id.providerServiceId = :serviceId
                        ORDER BY d.id.consumerServiceId
                        """)
        List<ServiceDependency> findDependentsOfProvider(
                        @Param("serviceId") UUID serviceId);

        @Query(value = """
                        WITH RECURSIVE impacted(service_id) AS (

                            SELECT id
                            FROM monitored_services
                            WHERE id = :rootServiceId
                              AND status = 'ACTIVE'

                            UNION

                            SELECT d.consumer_service_id
                            FROM service_dependencies d

                            JOIN impacted i
                                ON d.provider_service_id = i.service_id

                            JOIN monitored_services c
                                ON c.id = d.consumer_service_id

                            JOIN monitored_services p
                                ON p.id = d.provider_service_id

                            WHERE c.status = 'ACTIVE'
                              AND c.environment = p.environment
                        )

                        SELECT s.*
                        FROM monitored_services s
                        JOIN impacted i
                            ON s.id = i.service_id

                        WHERE s.id <> :rootServiceId
                        ORDER BY s.service_key, s.id
                        """, nativeQuery = true)
        List<MonitoredService> findImpactedServices(
                        @Param("rootServiceId") UUID rootServiceId);

        @Query("""
                        SELECT d.provider
                        FROM ServiceDependency d
                        WHERE d.id.consumerServiceId = :serviceId
                        ORDER BY d.id.providerServiceId
                        """)
        List<MonitoredService> findProvidersForInvestigation(
                        @Param("serviceId") UUID serviceId,
                        Pageable pageable);
}