package com.opspilot.monitoring.api;

import com.opspilot.integration.infrastructure.IntegrationGrantRepository;
import com.opspilot.monitoring.application.PolicyService;
import com.opspilot.monitoring.domain.MonitoringPolicy;
import com.opspilot.monitoring.infrastructure.HealthEndpoint;
import com.opspilot.monitoring.persistence.PolicyRepository;
import com.opspilot.monitoring.persistence.PolicyRepository.Endpoint;
import com.opspilot.workspace.domain.ProjectRole;
import com.opspilot.workspace.service.ProjectAccess;
import com.opspilot.workspace.service.ScopedResources;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/services/{serviceId}/monitoring")
public class PolicyController {

    private final ProjectAccess access;
    private final ScopedResources resources;
    private final PolicyRepository policies;
    private final PolicyService service;
    private final IntegrationGrantRepository grants;

    public PolicyController(ProjectAccess access, ScopedResources resources, PolicyRepository policies,
                            PolicyService service, IntegrationGrantRepository grants) {
        this.access = access;
        this.resources = resources;
        this.policies = policies;
        this.service = service;
        this.grants = grants;
    }

    public record Approval(@NotBlank @Size(max = 1024) String url) {}
    public record Grant(@NotBlank @Size(max = 128) String clientId,
                        @NotBlank @Size(max = 255) String subjectId,
                        @NotNull Boolean granted) {}
    public record Settings(MonitoringPolicy policy, List<Endpoint> endpoints,
                           List<IntegrationGrantRepository.Grant> grants) {}

    @ModelAttribute
    public void authorize(@AuthenticationPrincipal Jwt jwt,
                          @RequestHeader("X-OpsPilot-Project") UUID projectId,
                          @PathVariable UUID serviceId) {
        access.require(jwt, projectId, ProjectRole.ADMIN);
        resources.requireService(projectId, serviceId);
    }

    @GetMapping
    public Settings settings(@PathVariable UUID serviceId) {
        return new Settings(policies.find(serviceId).orElse(null), policies.endpoints(serviceId), grants.list(serviceId));
    }

    @PostMapping("/endpoints")
    public Endpoint approve(@RequestHeader("X-OpsPilot-Project") UUID projectId,
                            @PathVariable UUID serviceId, @Valid @RequestBody Approval approval) {
        try {
            HealthEndpoint.validate(approval.url());
        } catch (IllegalArgumentException invalid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid health endpoint");
        }
        return policies.approve(projectId, serviceId, approval.url());
    }

    @DeleteMapping("/endpoints/{endpointId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@PathVariable UUID serviceId, @PathVariable UUID endpointId) {
        try {
            policies.revoke(serviceId, endpointId);
        } catch (DataIntegrityViolationException inUse) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Endpoint is in use");
        }
    }

    @PutMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void configure(@PathVariable UUID serviceId, @Valid @RequestBody MonitoringPolicy policy) {
        try {
            service.save(serviceId, policy);
        } catch (DataIntegrityViolationException revoked) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Endpoint is no longer approved");
        }
    }

    @PutMapping("/grants")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void grant(@PathVariable UUID serviceId, @Valid @RequestBody Grant grant) {
        grants.setGrant(serviceId, grant.clientId(), grant.subjectId(), grant.granted());
    }
}
