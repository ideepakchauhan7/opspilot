package com.opspilot.registry.api;

import com.opspilot.registry.application.RegistryService;
import com.opspilot.registry.domain.ServiceEnvironment;
import com.opspilot.registry.domain.ServiceStatus;
import com.opspilot.workspace.domain.ProjectRole;
import com.opspilot.workspace.service.ProjectAccess;
import com.opspilot.workspace.service.ScopedResources;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.sql.SQLException;
import java.util.UUID;

import jakarta.validation.Valid;

import static com.opspilot.registry.application.RegistryModels.*;

@RestController
@RequestMapping("/api/v1/services")
public class RegistryController {

        private final RegistryService registryService;
        private final ProjectAccess projectAccess;
        private final ScopedResources scopedResources;

        public RegistryController(
                        RegistryService registryService,
                        ProjectAccess projectAccess,
                        ScopedResources scopedResources) {
                this.registryService = registryService;
                this.projectAccess = projectAccess;
                this.scopedResources = scopedResources;
        }

        @PostMapping
        @ResponseStatus(HttpStatus.CREATED)
        public ServiceSummary register(
                        @AuthenticationPrincipal Jwt jwt,
                        @RequestHeader("X-OpsPilot-Project") UUID projectId,
                        @Valid @RequestBody RegisterService request) {
                projectAccess.require(
                                jwt, projectId, ProjectRole.ENGINEER);

                return registryService.register(projectId, request);
        }

        @GetMapping("/{serviceId}")
        public ServiceSummary getService(
                        @AuthenticationPrincipal Jwt jwt,
                        @RequestHeader("X-OpsPilot-Project") UUID projectId,
                        @PathVariable UUID serviceId) {
                projectAccess.require(jwt, projectId, ProjectRole.VIEWER);
                scopedResources.requireService(projectId, serviceId);
                return registryService.getService(serviceId);
        }

        @GetMapping
        public ServicePage listServices(
                        @AuthenticationPrincipal Jwt jwt,
                        @RequestHeader("X-OpsPilot-Project") UUID projectId,
                        @RequestParam(defaultValue = "PRODUCTION") ServiceEnvironment environment,

                        @RequestParam(defaultValue = "ACTIVE") ServiceStatus status,

                        @RequestParam(defaultValue = "") String prefix,

                        @RequestParam(defaultValue = "0") int page,

                        @RequestParam(defaultValue = "20") int size) {

                projectAccess.require(jwt, projectId, ProjectRole.VIEWER);
                return registryService.listServices(
                                projectId,
                                environment,
                                status,
                                prefix,
                                page,
                                size);
        }

        @PostMapping("/{consumerId}/dependencies")
        @ResponseStatus(HttpStatus.CREATED)
        public void createDependency(
                        @AuthenticationPrincipal Jwt jwt,
                        @RequestHeader("X-OpsPilot-Project") UUID projectId,
                        @PathVariable UUID consumerId,
                        @Valid @RequestBody CreateDependency request) {
                projectAccess.require(
                                jwt, projectId, ProjectRole.ENGINEER);

                scopedResources.requireService(
                                projectId, consumerId);

                scopedResources.requireService(
                                projectId, request.providerServiceId());
                registryService.connect(
                                consumerId,
                                request.providerServiceId());
        }

        @GetMapping("/{serviceId}/impact")
        public ImpactResponse analyzeImpact(
                        @AuthenticationPrincipal Jwt jwt,
                        @RequestHeader("X-OpsPilot-Project") UUID projectId,
                        @PathVariable UUID serviceId) {
                projectAccess.require(
                                jwt, projectId, ProjectRole.VIEWER);

                scopedResources.requireService(projectId, serviceId);

                return registryService.analyzeImpact(serviceId);
        }

        @GetMapping("/{serviceId}/dependencies")
        public DependencyView getDependencies(
                        @AuthenticationPrincipal Jwt jwt,
                        @RequestHeader("X-OpsPilot-Project") UUID projectId,
                        @PathVariable UUID serviceId) {
                projectAccess.require(jwt, projectId, ProjectRole.VIEWER);
                scopedResources.requireService(projectId, serviceId);
                return registryService.getDependencies(serviceId);
        }

        @ExceptionHandler(DataIntegrityViolationException.class)
        public ProblemDetail handleConstraintViolation(
                        DataIntegrityViolationException exception) {

                Throwable cause = exception;

                while (cause != null) {

                        if (cause instanceof SQLException sqlException
                                        && "23505".equals(
                                                        sqlException.getSQLState())) {

                                return ProblemDetail.forStatusAndDetail(
                                                HttpStatus.CONFLICT,
                                                "The requested record already exists");
                        }

                        cause = cause.getCause();
                }

                return ProblemDetail.forStatusAndDetail(
                                HttpStatus.INTERNAL_SERVER_ERROR,
                                "The database could not complete the operation");
        }
}
