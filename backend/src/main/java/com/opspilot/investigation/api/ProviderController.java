package com.opspilot.investigation.api;

import com.opspilot.investigation.application.ProviderSettings;
import com.opspilot.workspace.domain.ProjectRole;
import com.opspilot.workspace.service.ProjectAccess;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/ai")
public class ProviderController {
    private final ProjectAccess access;
    private final ProviderSettings settings;

    public ProviderController(ProjectAccess access, ProviderSettings settings) {
        this.access = access;
        this.settings = settings;
    }

    @ModelAttribute
    public void authorize(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID projectId) {
        access.require(jwt, projectId, ProjectRole.ADMIN);
    }

    @GetMapping
    public ProviderSettings.View get(@PathVariable UUID projectId) {
        return settings.get(projectId);
    }

    @PutMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void replace(@PathVariable UUID projectId, @RequestBody ProviderSettings.Selection selection) {
        settings.save(projectId, selection);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reset(@PathVariable UUID projectId) {
        settings.reset(projectId);
    }
}
