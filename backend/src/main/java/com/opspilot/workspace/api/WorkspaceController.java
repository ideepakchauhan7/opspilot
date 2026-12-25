package com.opspilot.workspace.api;

import com.opspilot.workspace.api.WorkspaceModels.*;
import com.opspilot.workspace.service.*;

import jakarta.validation.Valid;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class WorkspaceController {

    private final WorkspaceService workspaces;
    private final InvitationService invitations;

    public WorkspaceController(
            WorkspaceService workspaces,
            InvitationService invitations
    ) {
        this.workspaces = workspaces;
        this.invitations = invitations;
    }

    @PostMapping("/workspaces")
    @ResponseStatus(HttpStatus.CREATED)
    public WorkspaceView createWorkspace(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateWorkspace request
    ) {
        return workspaces.createWorkspace(jwt, request);
    }

    @GetMapping("/workspaces")
    public List<WorkspaceView> listWorkspaces(
            @AuthenticationPrincipal Jwt jwt
    ) {
        return workspaces.listWorkspaces(jwt);
    }

    @PostMapping("/workspaces/{workspaceId}/projects")
    @ResponseStatus(HttpStatus.CREATED)
    public ProjectView createProject(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID workspaceId,
            @Valid @RequestBody CreateProject request
    ) {
        return workspaces.createProject(jwt, workspaceId, request);
    }

    @GetMapping("/workspaces/{workspaceId}/projects")
    public List<ProjectView> listProjects(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID workspaceId
    ) {
        return workspaces.listProjects(jwt, workspaceId);
    }

    @GetMapping("/workspaces/{workspaceId}/members")
    public List<MemberView> listMembers(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID workspaceId
    ) {
        return workspaces.listMembers(jwt, workspaceId);
    }

    @DeleteMapping("/workspaces/{workspaceId}/members/{identityId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeMember(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID workspaceId,
            @PathVariable UUID identityId
    ) {
        workspaces.removeMember(jwt, workspaceId, identityId);
    }

    @DeleteMapping("""
        /workspaces/{workspaceId}/projects/{projectId}/members/{identityId}""")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeProjectMember(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID workspaceId,
            @PathVariable UUID projectId,
            @PathVariable UUID identityId
    ) {
        workspaces.removeProjectMember(
                jwt, workspaceId, projectId, identityId
        );
    }

    @PatchMapping("""
        /workspaces/{workspaceId}/projects/{projectId}/members/{identityId}""")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changeProjectRole(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID workspaceId,
            @PathVariable UUID projectId,
            @PathVariable UUID identityId,
            @Valid @RequestBody ChangeProjectRole request
    ) {
        workspaces.changeProjectRole(
                jwt, workspaceId, projectId,
                identityId, request.role()
        );
    }

    @PostMapping("/workspaces/{workspaceId}/invitations")
    public ResponseEntity<InvitationCreated> createInvitation(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID workspaceId,
            @Valid @RequestBody CreateInvitation request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(invitations.create(jwt, workspaceId, request));
    }

    @PostMapping("/invitations/accept")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void acceptInvitation(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody AcceptInvitation request
    ) {
        invitations.accept(jwt, request.token());
    }

    @DeleteMapping("/workspaces/{workspaceId}/invitations/{invitationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeInvitation(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID workspaceId,
            @PathVariable UUID invitationId
    ) {
        invitations.revoke(jwt, workspaceId, invitationId);
    }
}