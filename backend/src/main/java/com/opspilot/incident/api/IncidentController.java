package com.opspilot.incident.api;

import com.opspilot.incident.application.IncidentService;
import com.opspilot.incident.domain.IncidentSeverity;
import com.opspilot.incident.domain.IncidentStatus;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

import static com.opspilot.incident.application.IncidentModels.*;

@RestController
@RequestMapping("/api/v1/incidents")
public class IncidentController {

    private final IncidentService service;

    public IncidentController(IncidentService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public IncidentDetail create(
            @Valid @RequestBody CreateIncident request
    ) {

        return service.create(request);
    }

    @GetMapping("/{incidentId}")
    public IncidentDetail getIncident(
            @PathVariable UUID incidentId
    ) {

        return service.getIncident(incidentId);
    }

    @GetMapping
    public IncidentPage listIncidents(

            @RequestParam(required = false)
            IncidentStatus status,

            @RequestParam(required = false)
            IncidentSeverity severity,

            @RequestParam(defaultValue = "0")
            int page,

            @RequestParam(defaultValue = "20")
            int size
    ) {

        return service.listIncidents(
                status,
                severity,
                page,
                size
        );
    }

    @PatchMapping("/{incidentId}/acknowledge")
    public IncidentDetail acknowledge(
            @PathVariable UUID incidentId
    ) {

        return service.acknowledge(incidentId);
    }

    @PatchMapping("/{incidentId}/resolve")
    public IncidentDetail resolve(

            @PathVariable UUID incidentId,

            @Valid @RequestBody ResolveIncident request
    ) {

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