package com.opspilot.registry.application;

import com.opspilot.registry.domain.*;
import com.opspilot.registry.persistence.*;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.UUID;

import static com.opspilot.registry.application.RegistryModels.*;

@Service
@Transactional(readOnly = true)
public class RegistryService {

        private final MonitoredServiceRepository serviceRepository;

        private final ServiceDependencyRepository dependencyRepository;

        private final ServiceDependencyWriter dependencyWriter;

        public RegistryService(
                        MonitoredServiceRepository serviceRepository,
                        ServiceDependencyRepository dependencyRepository,
                        ServiceDependencyWriter dependencyWriter) {
                this.serviceRepository = serviceRepository;
                this.dependencyRepository = dependencyRepository;
                this.dependencyWriter = dependencyWriter;
        }

        @Transactional
        public ServiceSummary register(UUID projectId, RegisterService request) {

                MonitoredService service;

                try {
                        service = MonitoredService.register(
                                        request.serviceKey(),
                                        request.displayName(),
                                        request.environment(),
                                        Instant.now(),
                                        projectId);
                } catch (IllegalArgumentException exception) {
                        throw new ResponseStatusException(
                                        HttpStatus.BAD_REQUEST,
                                        exception.getMessage());
                }

                if (serviceRepository.existsByProjectIdAndServiceKeyAndEnvironment(
                                projectId,
                                service.getServiceKey(),
                                service.getEnvironment())) {
                        throw new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        "Service already registered");
                }

                return toSummary(
                                serviceRepository.saveAndFlush(service));
        }

        @Transactional
        public void connect(
                        UUID consumerId,
                        UUID providerId) {

                MonitoredService consumer = findService(consumerId);

                MonitoredService provider = findService(providerId);

                ServiceDependency dependency;

                try {
                        dependency = ServiceDependency.connect(
                                        consumer,
                                        provider,
                                        Instant.now());
                } catch (IllegalArgumentException | IllegalStateException exception) {

                        throw new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        exception.getMessage());
                }

                if (dependencyRepository.existsById(
                                dependency.getId())) {
                        throw new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        "Dependency already exists");
                }

                dependencyWriter.insert(dependency);
        }

        public ServiceSummary getService(UUID serviceId) {

                return toSummary(findService(serviceId));
        }

        public ServicePage listServices(
                        UUID projectId,
                        ServiceEnvironment environment,
                        ServiceStatus status,
                        String prefix,
                        int page,
                        int size) {

                if (page < 0 || size < 1 || size > 100) {
                        throw new ResponseStatusException(
                                        HttpStatus.BAD_REQUEST,
                                        "Invalid pagination parameters");
                }

                var result = serviceRepository
                                .findByProjectIdAndEnvironmentAndStatusAndServiceKeyStartingWith(
                                                projectId,
                                                environment,
                                                status,
                                                prefix,
                                                PageRequest.of(
                                                                page,
                                                                size,
                                                                Sort.by("serviceKey")
                                                                                .and(Sort.by("id"))))
                                .map(RegistryService::toSummary);

                return new ServicePage(
                                result.getContent(),
                                result.getNumber(),
                                result.getSize(),
                                result.getTotalElements(),
                                result.getTotalPages());
        }

        public ImpactResponse analyzeImpact(UUID rootServiceId) {

                MonitoredService root = findService(rootServiceId);

                if (!root.isActive()) {
                        throw new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        "Impact analysis requires an active service");
                }

                var impactedServices = dependencyRepository
                                .findImpactedServices(rootServiceId)
                                .stream()
                                .map(RegistryService::toSummary)
                                .toList();

                return new ImpactResponse(
                                toSummary(root),
                                impactedServices.size(),
                                impactedServices);
        }

        private MonitoredService findService(UUID serviceId) {

                if (serviceId == null) {
                        throw new ResponseStatusException(
                                        HttpStatus.BAD_REQUEST,
                                        "Service ID is required");
                }

                return serviceRepository.findById(serviceId)
                                .orElseThrow(() -> new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "Service not found"));
        }

        private static ServiceSummary toSummary(
                        MonitoredService service) {
                return new ServiceSummary(
                                service.getId(),
                                service.getServiceKey(),
                                service.getDisplayName(),
                                service.getEnvironment(),
                                service.getStatus());
        }

        public java.util.List<ServiceSummary> directProvidersForInvestigation(UUID serviceId) {

                return dependencyRepository
                                .findProvidersForInvestigation(
                                                serviceId,
                                                PageRequest.of(0, 5))
                                .stream()
                                .map(RegistryService::toSummary)
                                .toList();
        }

        public DependencyView getDependencies(UUID serviceId) {

                MonitoredService service = findService(serviceId);

                var providers = dependencyRepository
                                .findDependenciesOfConsumer(serviceId)
                                .stream()
                                .map(dependency -> toSummary(
                                                dependency.getProvider()))
                                .toList();

                var consumers = dependencyRepository
                                .findDependentsOfProvider(serviceId)
                                .stream()
                                .map(dependency -> toSummary(
                                                dependency.getConsumer()))
                                .toList();

                return new DependencyView(
                                toSummary(service),
                                providers,
                                consumers);
        }
}
