package com.opspilot.incident.api;

import com.opspilot.incident.application.IncidentService;
import com.opspilot.incident.domain.IncidentSeverity;
import com.opspilot.incident.domain.IncidentStatus;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.annotation.*;

import com.opspilot.workspace.domain.ProjectRole;
import com.opspilot.workspace.service.ProjectAccess;
import com.opspilot.workspace.service.ScopedResources;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import java.util.UUID;

import static com.opspilot.incident.application.IncidentModels.*;

@RestController
@RequestMapping("/api/v1/incidents")
public class IncidentController {

    private final IncidentService service;

    private final ProjectAccess access;
    private final ScopedResources resources;

    public IncidentController(IncidentService service, ProjectAccess access, ScopedResources resources) {
        this.access = access;
        this.resources = resources;
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public IncidentDetail create(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader("X-OpsPilot-Project") UUID projectId,
            @Valid @RequestBody CreateIncident request
    ) {
        access.require(jwt, projectId, ProjectRole.ENGINEER);
        resources.requireService(projectId, request.rootServiceId());

        return service.create(request);
    }

    @GetMapping("/{incidentId}")
    public IncidentDetail getIncident(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader("X-OpsPilot-Project") UUID projectId,
            @PathVariable UUID incidentId
    ) {
        access.require(jwt, projectId, ProjectRole.VIEWER);
        resources.requireIncident(projectId, incidentId);

        return service.getIncident(incidentId);
    }

    @GetMapping
    public IncidentPage listIncidents(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader("X-OpsPilot-Project") UUID projectId,

            @RequestParam(required = false)
            IncidentStatus status,

            @RequestParam(required = false)
            IncidentSeverity severity,

            @RequestParam(defaultValue = "0")
            int page,

            @RequestParam(defaultValue = "20")
            int size
    ) {
        access.require(jwt, projectId, ProjectRole.VIEWER);

        return service.listIncidents(
                projectId,
                status,
                severity,
                page,
                size
        );
    }

    @PatchMapping("/{incidentId}/acknowledge")
    public IncidentDetail acknowledge(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader("X-OpsPilot-Project") UUID projectId,
            @PathVariable UUID incidentId
    ) {
        access.require(jwt, projectId, ProjectRole.ENGINEER);
        resources.requireIncident(projectId, incidentId);

        return service.acknowledge(incidentId);
    }

    @PatchMapping("/{incidentId}/resolve")
    public IncidentDetail resolve(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader("X-OpsPilot-Project") UUID projectId,

            @PathVariable UUID incidentId,

            @Valid @RequestBody ResolveIncident request
    ) {
        access.require(jwt, projectId, ProjectRole.ENGINEER);
        resources.requireIncident(projectId, incidentId);

        return service.resolve(incidentId, request);
    }

    @ExceptionHandler(
            ObjectOptimisticLockingFailureException.class
    )
    public ProblemDetail handleConcurrentUpdate(
            ObjectOptimisticLockingFailureException exception
    ) {

        return ProblemDetail.forStatusAndDetail(
                HttpStatus.CONFLICT,
                "Incident was updated concurrently. Refresh and retry."
        );
    }
}