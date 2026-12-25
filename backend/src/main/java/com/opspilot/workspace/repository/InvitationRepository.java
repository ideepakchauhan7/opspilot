package com.opspilot.workspace.repository;

import com.opspilot.workspace.domain.ProjectRole;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

@Repository
public class InvitationRepository {

    private final JdbcClient jdbc;

    public InvitationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record Invitation(
            UUID id,
            UUID workspaceId,
            UUID projectId,
            String email,
            ProjectRole role
    ) {}

    public void insert(
            UUID id,
            UUID workspaceId,
            UUID projectId,
            String email,
            ProjectRole role,
            String tokenHash,
            UUID createdBy,
            Instant expiresAt
    ) {
        jdbc.sql("""
            INSERT INTO invitations (
                id, workspace_id, project_id, email,
                project_role, token_hash,
                created_by, expires_at
            )
            VALUES (
                :id, :workspace, :project, :email,
                :role, :hash, :creator, :expires
            )
            """)
            .param("id", id)
            .param("workspace", workspaceId)
            .param("project", projectId)
            .param("email", email)
            .param("role", role.name())
            .param("hash", tokenHash)
            .param("creator", createdBy)
            .param("expires", OffsetDateTime.ofInstant(
                    expiresAt, ZoneOffset.UTC))
            .update();
    }

    public Optional<Invitation> lockActive(String tokenHash) {
        return jdbc.sql("""
            SELECT id, workspace_id, project_id,
                   email, project_role
            FROM invitations
            WHERE token_hash = :hash
              AND accepted_at IS NULL
              AND revoked_at IS NULL
              AND expires_at > clock_timestamp()
            FOR UPDATE
            """)
            .param("hash", tokenHash)
            .query((rs, row) -> new Invitation(
                rs.getObject("id", UUID.class),
                rs.getObject("workspace_id", UUID.class),
                rs.getObject("project_id", UUID.class),
                rs.getString("email"),
                ProjectRole.valueOf(rs.getString("project_role"))
            ))
            .optional();
    }

    public void markAccepted(UUID id, UUID identityId) {
        int changed = jdbc.sql("""
            UPDATE invitations
            SET accepted_at = clock_timestamp(),
                accepted_by = :identity
            WHERE id = :id
              AND accepted_at IS NULL
              AND revoked_at IS NULL
              AND expires_at > clock_timestamp()
            """)
            .param("id", id)
            .param("identity", identityId)
            .update();

        if (changed != 1) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST,
                    "Invitation is no longer valid"
            );
        }
    }

    public int revoke(UUID workspaceId, UUID invitationId) {
        return jdbc.sql("""
            UPDATE invitations
            SET revoked_at = clock_timestamp()
            WHERE workspace_id = :workspace
              AND id = :id
              AND accepted_at IS NULL
              AND revoked_at IS NULL
            """)
            .param("workspace", workspaceId)
            .param("id", invitationId)
            .update();
    }
}