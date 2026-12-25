package com.opspilot.monitoring.api;

import com.opspilot.monitoring.application.MonitoringService;
import com.opspilot.monitoring.domain.HealthMonitor;

import com.opspilot.workspace.service.ProjectAccess;
import com.opspilot.workspace.service.ScopedResources;
import com.opspilot.workspace.domain.ProjectRole;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/monitoring")
public class MonitoringController {

    private final MonitoringService service;

    private final ProjectAccess access;
    private final ScopedResources resources;

    public MonitoringController(ProjectAccess access, ScopedResources resources,
            MonitoringService service
    ) {
        this.service = service;
        this.access = access;
        this.resources = resources;
    }

    @GetMapping("/{serviceId}")
    public HealthMonitor.Snapshot getHealth(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader("X-OpsPilot-Project") UUID projectId,
            @PathVariable UUID serviceId
    ) {

        access.require(jwt, projectId, ProjectRole.VIEWER);
        resources.requireService(projectId, serviceId);
        return service.getHealth(serviceId);
    }

    @GetMapping
    public MonitoringService.HealthPage listHealth(

            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader("X-OpsPilot-Project") UUID projectId,
            @RequestParam(defaultValue = "0")
            int page,

            @RequestParam(defaultValue = "20")
            int size
    ) {

        access.require(jwt, projectId, ProjectRole.VIEWER);
        return service.listHealth(projectId, page, size);
    }
}