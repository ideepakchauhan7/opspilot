package com.opspilot.monitoring.persistence;

import com.opspilot.monitoring.domain.HealthMonitor;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface HealthMonitorRepository
                extends JpaRepository<HealthMonitor, UUID> {

        @Modifying
        @Query(value = """
                        INSERT INTO service_health_monitors(service_id)
                        VALUES (:serviceId)
                        ON CONFLICT (service_id) DO NOTHING
                        """, nativeQuery = true)
        void ensureExists(
                        @Param("serviceId") UUID serviceId);

        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("""
                        SELECT monitor
                        FROM HealthMonitor monitor
                        WHERE monitor.serviceId = :serviceId
                        """)
        Optional<HealthMonitor> findForUpdate(
                        @Param("serviceId") UUID serviceId);

        @Query("""
                        SELECT monitor FROM HealthMonitor monitor
                        JOIN MonitoredService service ON service.id = monitor.serviceId
                        WHERE service.projectId = :projectId
                        """)
        org.springframework.data.domain.Page<HealthMonitor> findByProject(
                        @Param("projectId") UUID projectId, org.springframework.data.domain.Pageable pageable);

        @Query("""
                        SELECT monitor FROM HealthMonitor monitor
                        JOIN MonitoredService service ON service.id = monitor.serviceId
                        WHERE service.projectId = :projectId
                        """)
        List<HealthMonitor> findAllByProjectId(
                        @Param("projectId") UUID projectId);
}
