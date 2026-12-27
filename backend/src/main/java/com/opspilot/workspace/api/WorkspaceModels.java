package com.opspilot.workspace.api;

import com.opspilot.workspace.domain.ProjectRole;
import jakarta.validation.constraints.*;

import java.time.Instant;
import java.util.UUID;

public final class WorkspaceModels {

    private WorkspaceModels() {
    }

    public record CreateWorkspace(
            @NotBlank @Size(max = 120) String name
    ) {}

    public record CreateProject(
            @NotBlank @Size(max = 120) String name
    ) {}

    public record WorkspaceView(
            UUID id,
            String name,
            String role
    ) {}

    public record ProjectView(
            UUID id,
            UUID workspaceId,
            String name,
            ProjectRole role
    ) {}

    public record MemberView(
            UUID identityId,
            String role,
            java.util.Map<UUID, ProjectRole> projectRoles
    ) {}

    public record CreateInvitation(
            @NotNull UUID projectId,
            @NotBlank @Email @Size(max = 320) String email,
            @NotNull ProjectRole role
    ) {}

    public record InvitationCreated(
            UUID id,
            String token,
            Instant expiresAt
    ) {}

    public record AcceptInvitation(
            @NotBlank
            @Pattern(regexp = "[A-Za-z0-9_-]{43}")
            String token
    ) {}

    public record ChangeProjectRole(
            @NotNull ProjectRole role
    ) {}
}