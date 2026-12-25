package com.opspilot.registry.persistence;

import com.opspilot.registry.domain.MonitoredService;
import com.opspilot.registry.domain.ServiceEnvironment;
import com.opspilot.registry.domain.ServiceStatus;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface MonitoredServiceRepository
                extends JpaRepository<MonitoredService, UUID> {

        Optional<MonitoredService> findByServiceKeyAndEnvironment(
                        String serviceKey,
                        ServiceEnvironment environment);

        boolean existsByServiceKeyAndEnvironment(
                        String serviceKey,
                        ServiceEnvironment environment);

        Page<MonitoredService> findByProjectIdAndEnvironmentAndStatusAndServiceKeyStartingWith(
                        UUID projectId,
                        ServiceEnvironment environment,
                        ServiceStatus status,
                        String serviceKeyPrefix,
                        Pageable pageable);

        Optional<MonitoredService> findByProjectIdAndServiceKeyAndEnvironment(
                        UUID projectId,
                        String serviceKey,
                        ServiceEnvironment environment);

        boolean existsByProjectIdAndServiceKeyAndEnvironment(
                        UUID projectId,
                        String serviceKey,
                        ServiceEnvironment environment);

        Optional<MonitoredService> findByIdAndProjectId(
                        UUID id,
                        UUID projectId);

        Page<MonitoredService> findAllByProjectId(
                        UUID projectId,
                        Pageable pageable);
}
