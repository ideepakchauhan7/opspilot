package com.opspilot.workspace.service;

import com.opspilot.identity.service.IdentityService;
import com.opspilot.workspace.api.WorkspaceModels.*;
import com.opspilot.workspace.domain.*;
import com.opspilot.workspace.repository.*;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
@Transactional
public class WorkspaceService {

    private final WorkspaceRepository workspaces;
    private final ProjectRepository projects;
    private final MembershipRepository memberships;
    private final IdentityService identities;
    private final ProjectAccess access;

    public WorkspaceService(
            WorkspaceRepository workspaces,
            ProjectRepository projects,
            MembershipRepository memberships,
            IdentityService identities,
            ProjectAccess access
    ) {
        this.workspaces = workspaces;
        this.projects = projects;
        this.memberships = memberships;
        this.identities = identities;
        this.access = access;
    }

    @PreAuthorize("hasRole('ADMIN')")
    public WorkspaceView createWorkspace(
            Jwt jwt, CreateWorkspace request
    ) {
        UUID userId = identities.resolve(jwt).getId();

        Workspace workspace = workspaces.saveAndFlush(
                new Workspace(request.name())
        );

        memberships.addWorkspaceMember(
                workspace.getId(),
                userId,
                "ADMIN"
        );

        return new WorkspaceView(
                workspace.getId(),
                workspace.getName(),
                "ADMIN"
        );
    }

    public List<WorkspaceView> listWorkspaces(Jwt jwt) {
        return memberships.listWorkspaces(
                identities.resolve(jwt).getId()
        );
    }

    public ProjectView createProject(
            Jwt jwt,
            UUID workspaceId,
            CreateProject request
    ) {
        access.requireWorkspaceAdmin(jwt, workspaceId);

        Project project = projects.saveAndFlush(
                new Project(workspaceId, request.name())
        );

        return new ProjectView(
                project.getId(),
                workspaceId,
                project.getName(),
                ProjectRole.ADMIN
        );
    }

    public List<ProjectView> listProjects(
            Jwt jwt, UUID workspaceId
    ) {
        UUID userId = access.requireWorkspaceMember(jwt, workspaceId);

        return memberships.listProjects(workspaceId, userId);
    }

    public List<MemberView> listMembers(
            Jwt jwt, UUID workspaceId
    ) {
        access.requireWorkspaceAdmin(jwt, workspaceId);
        return memberships.listMembers(workspaceId);
    }

    public void removeMember(
            Jwt jwt, UUID workspaceId, UUID identityId
    ) {
        access.requireWorkspaceAdmin(jwt, workspaceId);

        if (memberships.removeWorkspaceMember(
                workspaceId, identityId) == 0) {
            throw notFound();
        }
    }

    public void removeProjectMember(
            Jwt jwt,
            UUID workspaceId,
            UUID projectId,
            UUID identityId
    ) {
        requireManagedProject(jwt, workspaceId, projectId);

        if (memberships.removeProjectMember(
                projectId, identityId) == 0) {
            throw notFound();
        }
    }

    public void changeProjectRole(
            Jwt jwt,
            UUID workspaceId,
            UUID projectId,
            UUID identityId,
            ProjectRole role
    ) {
        requireManagedProject(jwt, workspaceId, projectId);

        if (memberships.changeProjectRole(
                projectId, identityId, role) == 0) {
            throw notFound();
        }
    }

    private void requireManagedProject(
            Jwt jwt, UUID workspaceId, UUID projectId
    ) {
        access.requireWorkspaceAdmin(jwt, workspaceId);

        if (!projects.existsByIdAndWorkspaceId(
                projectId, workspaceId)) {
            throw notFound();
        }
    }

    private ResponseStatusException notFound() {
        return new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Resource not found"
        );
    }
}