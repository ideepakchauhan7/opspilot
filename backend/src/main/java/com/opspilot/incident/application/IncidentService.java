package com.opspilot.incident.application;

import com.opspilot.incident.domain.*;
import com.opspilot.incident.persistence.IncidentRepository;

import com.opspilot.registry.application.RegistryService;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.UUID;
import java.util.stream.Collectors;

import static com.opspilot.incident.application.IncidentModels.*;

@Service
@Transactional(readOnly = true)
public class IncidentService {

        private final IncidentRepository repository;

        private final RegistryService registryService;

        public IncidentService(
                        IncidentRepository repository,
                        RegistryService registryService) {

                this.repository = repository;
                this.registryService = registryService;
        }

        @Transactional
        public IncidentDetail create(CreateIncident request) {

                var impact = registryService.analyzeImpact(
                                request.rootServiceId());

                var impactedIds = impact.impactedServices()
                                .stream()
                                .map(service -> service.id())
                                .collect(Collectors.toSet());

                Incident incident = Incident.open(
                                request.rootServiceId(),
                                request.title(),
                                request.description(),
                                request.severity(),
                                impactedIds,
                                Instant.now());

                return toDetail(
                                repository.saveAndFlush(incident));
        }

        @Transactional
        public IncidentDetail acknowledge(UUID incidentId) {

                Incident incident = findIncident(incidentId);

                try {
                        incident.acknowledge(Instant.now());
                } catch (IllegalStateException exception) {

                        throw new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        exception.getMessage());
                }

                repository.flush();

                return toDetail(incident);
        }

        @Transactional
        public IncidentDetail resolve(
                        UUID incidentId,
                        ResolveIncident request) {

                Incident incident = findIncident(incidentId);

                try {

                        incident.resolve(
                                        request.resolutionNote(),
                                        Instant.now());

                } catch (IllegalStateException exception) {

                        throw new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        exception.getMessage());

                } catch (IllegalArgumentException exception) {

                        throw new ResponseStatusException(
                                        HttpStatus.BAD_REQUEST,
                                        exception.getMessage());
                }

                repository.flush();

                return toDetail(incident);
        }

        public IncidentDetail getIncident(UUID incidentId) {

                return toDetail(findIncident(incidentId));
        }

        public IncidentPage listIncidents(
                        IncidentStatus status,
                        IncidentSeverity severity,
                        int page,
                        int size) {

                if (page < 0 || size < 1 || size > 100) {
                        throw new ResponseStatusException(
                                        HttpStatus.BAD_REQUEST,
                                        "Invalid pagination parameters");
                }

                PageRequest pageable = PageRequest.of(
                                page,
                                size,
                                Sort.by("createdAt")
                                                .descending()
                                                .and(Sort.by("id").descending()));

                Page<Incident> result;

                if (status != null && severity != null) {

                        result = repository.findByStatusAndSeverity(
                                        status,
                                        severity,
                                        pageable);

                } else if (status != null) {

                        result = repository.findByStatus(
                                        status,
                                        pageable);

                } else if (severity != null) {

                        result = repository.findBySeverity(
                                        severity,
                                        pageable);

                } else {

                        result = repository.findAll(pageable);
                }

                return new IncidentPage(
                                result.getContent()
                                                .stream()
                                                .map(IncidentService::toSummary)
                                                .toList(),

                                result.getNumber(),
                                result.getSize(),
                                result.getTotalElements(),
                                result.getTotalPages());
        }

        private Incident findIncident(UUID incidentId) {

                return repository.findById(incidentId)
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "Incident not found"));
        }

        private static IncidentSummary toSummary(
                        Incident incident) {

                return new IncidentSummary(
                                incident.getId(),
                                incident.getRootServiceId(),
                                incident.getTitle(),
                                incident.getSeverity(),
                                incident.getStatus(),
                                incident.getCreatedAt(),
                                incident.getAcknowledgedAt(),
                                incident.getResolvedAt(),
                                incident.getVersion());
        }

        private static IncidentDetail toDetail(
                        Incident incident) {

                var impactedIds = incident.getImpactedServiceIds()
                                .stream()
                                .sorted()
                                .toList();

                return new IncidentDetail(
                                toSummary(incident),
                                incident.getDescription(),
                                incident.getResolutionNote(),
                                impactedIds.size(),
                                impactedIds);
        }

        public java.util.List<HistoricalIncident> recentResolved(
                        UUID serviceId,
                        UUID currentIncidentId) {

                return repository
                                .findByRootServiceIdAndStatusAndIdNotOrderByResolvedAtDescIdDesc(
                                                serviceId,
                                                IncidentStatus.RESOLVED,
                                                currentIncidentId,
                                                PageRequest.of(0, 3))
                                .stream()
                                .map(incident -> new HistoricalIncident(
                                                incident.getId(),
                                                incident.getSeverity(),
                                                incident.getResolvedAt(),
                                                incident.getResolutionNote()))
                                .toList();
        }
}