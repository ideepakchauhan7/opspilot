package com.opspilot.workspace.service;

import com.opspilot.identity.service.IdentityService;
import com.opspilot.workspace.domain.ProjectRole;
import com.opspilot.workspace.repository.MembershipRepository;

import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Component
public class ProjectAccess {

    private final IdentityService identities;
    private final MembershipRepository memberships;

    public ProjectAccess(
            IdentityService identities,
            MembershipRepository memberships
    ) {
        this.identities = identities;
        this.memberships = memberships;
    }

    public ProjectRole require(
            Jwt jwt,
            UUID projectId,
            ProjectRole requiredRole
    ) {
        UUID identityId = identities.resolve(jwt).getId();

        ProjectRole actual = memberships
                .projectRole(projectId, identityId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Project not found"
                ));

        if (!actual.allows(requiredRole)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Insufficient project permissions"
            );
        }

        return actual;
    }

    public UUID requireWorkspaceMember(
            Jwt jwt, UUID workspaceId
    ) {
        UUID identityId = identities.resolve(jwt).getId();

        memberships.workspaceRole(workspaceId, identityId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Workspace not found"
                ));

        return identityId;
    }

    public UUID requireWorkspaceAdmin(
            Jwt jwt, UUID workspaceId
    ) {
        UUID identityId = requireWorkspaceMember(jwt, workspaceId);

        if (!"ADMIN".equals(
                memberships.workspaceRole(workspaceId, identityId)
                        .orElse(""))) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Workspace administrator required"
            );
        }

        return identityId;
    }
}