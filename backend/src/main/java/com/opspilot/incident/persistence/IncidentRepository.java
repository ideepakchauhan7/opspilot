package com.opspilot.incident.persistence;

import com.opspilot.incident.domain.Incident;
import com.opspilot.incident.domain.IncidentSeverity;
import com.opspilot.incident.domain.IncidentStatus;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface IncidentRepository
                extends JpaRepository<Incident, UUID> {

        Page<Incident> findByStatus(
                        IncidentStatus status,
                        Pageable pageable);

        Page<Incident> findBySeverity(
                        IncidentSeverity severity,
                        Pageable pageable);

        Page<Incident> findByStatusAndSeverity(
                        IncidentStatus status,
                        IncidentSeverity severity,
                        Pageable pageable);

        List<Incident> findByRootServiceIdAndStatusAndIdNotOrderByResolvedAtDescIdDesc(
                        UUID rootServiceId,
                        IncidentStatus status,
                        UUID excludedId,
                        Pageable pageable);

        Optional<Incident> findByIdAndProjectId(
                        UUID id,
                        UUID projectId);

        Page<Incident> findAllByProjectId(
                        UUID projectId,
                        Pageable pageable);

        @org.springframework.data.jpa.repository.Query("""
                SELECT i FROM Incident i
                WHERE i.projectId = :projectId
                  AND (:status IS NULL OR i.status = :status)
                  AND (:severity IS NULL OR i.severity = :severity)
                """)
        Page<Incident> searchProject(UUID projectId, IncidentStatus status, IncidentSeverity severity,
                                     Pageable pageable);
}
