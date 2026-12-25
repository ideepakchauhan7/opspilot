package com.opspilot.monitoring.application;

import com.opspilot.incident.application.IncidentService;
import com.opspilot.incident.application.IncidentModels.CreateIncident;
import com.opspilot.incident.domain.IncidentSeverity;

import com.opspilot.monitoring.config.MonitoringProperties;
import com.opspilot.monitoring.domain.HealthMonitor;
import com.opspilot.monitoring.domain.HealthObservation;
import com.opspilot.monitoring.persistence.HealthMonitorRepository;

import com.opspilot.registry.application.RegistryService;
import com.opspilot.registry.domain.ServiceStatus;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class MonitoringService {

        private final HealthMonitorRepository repository;

        private final IncidentService incidentService;

        private final RegistryService registryService;

        private final MonitoringProperties properties;

        public MonitoringService(
                        HealthMonitorRepository repository,
                        IncidentService incidentService,
                        RegistryService registryService,
                        MonitoringProperties properties) {

                this.repository = repository;
                this.incidentService = incidentService;
                this.registryService = registryService;
                this.properties = properties;
        }

        @Transactional
        public void record(
                        UUID serviceId,
                        HealthObservation observation) {

                record(serviceId, observation, properties.failureThreshold(), properties.recoveryThreshold());
        }

        @Transactional
        public void record(UUID serviceId, HealthObservation observation,
                           int failureThreshold, int recoveryThreshold) {
                var service = registryService.getService(serviceId);

                if (service.status() != ServiceStatus.ACTIVE) {
                        return;
                }

                repository.ensureExists(serviceId);

                HealthMonitor monitor = repository
                                .findForUpdate(serviceId)
                                .orElseThrow();

                var transition = monitor.apply(
                                observation,
                                failureThreshold, recoveryThreshold);

                if (transition == HealthMonitor.Transition.OUTAGE_STARTED) {

                        var incident = incidentService.create(
                                        new CreateIncident(
                                                        serviceId,

                                                        "Service unavailable: "
                                                                        + service.serviceKey(),

                                                        """
                                                                        Automatic monitoring detected \
                                                                        consecutive health-check failures.
                                                                        Latest outcome: %s.
                                                                        HTTP status: %s.
                                                                        Observed latency: %d ms.
                                                                        """.formatted(
                                                                        observation.outcome(),
                                                                        observation.httpStatus(),
                                                                        observation.latencyMs()),

                                                        IncidentSeverity.SEV2));

                        monitor.linkIncident(
                                        incident.incident().id());
                }

                // RECOVERED is stored by the domain state machine.
                // Incident resolution remains an engineer's decision.
                // Hibernate persists the managed monitor using dirty checking.
        }

        public HealthMonitor.Snapshot getHealth(UUID serviceId) {

                return repository.findById(serviceId)
                                .map(HealthMonitor::snapshot)
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "No health observations recorded"));
        }

        public HealthPage listHealth(UUID projectId, int page, int size) {

                if (page < 0 || size < 1 || size > 100) {

                        throw new ResponseStatusException(
                                        HttpStatus.BAD_REQUEST,
                                        "Invalid pagination parameters");
                }

                var result = repository.findByProject(projectId,
                                PageRequest.of(
                                                page,
                                                size,
                                                Sort.by("serviceId")));

                return new HealthPage(
                                result.getContent()
                                                .stream()
                                                .map(HealthMonitor::snapshot)
                                                .toList(),

                                result.getNumber(),
                                result.getSize(),
                                result.getTotalElements(),
                                result.getTotalPages());
        }

        public record HealthPage(
                        List<HealthMonitor.Snapshot> content,
                        int page,
                        int size,
                        long totalElements,
                        int totalPages) {
        }

        public Map<UUID, HealthMonitor.Snapshot> findHealthSnapshots(
                        List<UUID> serviceIds) {

                return repository.findAllById(serviceIds)
                                .stream()
                                .map(HealthMonitor::snapshot)
                                .collect(Collectors.toMap(
                                                HealthMonitor.Snapshot::serviceId,
                                                snapshot -> snapshot));
        }
}