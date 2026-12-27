package com.opspilot.workspace.repository;

import com.opspilot.workspace.api.WorkspaceModels.*;
import com.opspilot.workspace.domain.ProjectRole;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class MembershipRepository {

    private final JdbcClient jdbc;

    public MembershipRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void addWorkspaceMember(
            UUID workspaceId, UUID identityId, String role
    ) {
        jdbc.sql("""
            INSERT INTO workspace_memberships
                (workspace_id, identity_id, role)
            VALUES (:workspace, :identity, :role)
            ON CONFLICT (workspace_id, identity_id) DO NOTHING
            """)
            .param("workspace", workspaceId)
            .param("identity", identityId)
            .param("role", role)
            .update();
    }

    public void addProjectMember(
            UUID workspaceId,
            UUID projectId,
            UUID identityId,
            ProjectRole role
    ) {
        jdbc.sql("""
            INSERT INTO project_memberships
                (workspace_id, project_id, identity_id, role)
            VALUES (:workspace, :project, :identity, :role)
            ON CONFLICT (project_id, identity_id) DO NOTHING
            """)
            .param("workspace", workspaceId)
            .param("project", projectId)
            .param("identity", identityId)
            .param("role", role.name())
            .update();
    }

    public Optional<String> workspaceRole(
            UUID workspaceId, UUID identityId
    ) {
        return jdbc.sql("""
            SELECT role
            FROM workspace_memberships
            WHERE workspace_id = :workspace
              AND identity_id = :identity
            """)
            .param("workspace", workspaceId)
            .param("identity", identityId)
            .query(String.class)
            .optional();
    }

    public Optional<ProjectRole> projectRole(
            UUID projectId, UUID identityId
    ) {
        return jdbc.sql("""
            SELECT CASE
                WHEN wm.role = 'ADMIN' THEN 'ADMIN'
                ELSE pm.role
            END AS effective_role
            FROM projects p
            JOIN workspace_memberships wm
              ON wm.workspace_id = p.workspace_id
             AND wm.identity_id = :identity
            LEFT JOIN project_memberships pm
              ON pm.project_id = p.id
             AND pm.identity_id = wm.identity_id
            WHERE p.id = :project
              AND (wm.role = 'ADMIN' OR pm.role IS NOT NULL)
            """)
            .param("project", projectId)
            .param("identity", identityId)
            .query((rs, row) ->
                ProjectRole.valueOf(rs.getString("effective_role")))
            .optional();
    }

    public List<WorkspaceView> listWorkspaces(UUID identityId) {
        return jdbc.sql("""
            SELECT w.id, w.name, wm.role
            FROM workspaces w
            JOIN workspace_memberships wm
              ON wm.workspace_id = w.id
            WHERE wm.identity_id = :identity
            ORDER BY w.name
            """)
            .param("identity", identityId)
            .query((rs, row) -> new WorkspaceView(
                rs.getObject("id", UUID.class),
                rs.getString("name"),
                rs.getString("role")
            ))
            .list();
    }

    public List<ProjectView> listProjects(
            UUID workspaceId, UUID identityId
    ) {
        return jdbc.sql("""
            SELECT p.id, p.workspace_id, p.name,
                CASE
                    WHEN wm.role = 'ADMIN' THEN 'ADMIN'
                    ELSE pm.role
                END AS effective_role
            FROM projects p
            JOIN workspace_memberships wm
              ON wm.workspace_id = p.workspace_id
             AND wm.identity_id = :identity
            LEFT JOIN project_memberships pm
              ON pm.project_id = p.id
             AND pm.identity_id = wm.identity_id
            WHERE p.workspace_id = :workspace
              AND (wm.role = 'ADMIN' OR pm.role IS NOT NULL)
            ORDER BY p.name
            """)
            .param("workspace", workspaceId)
            .param("identity", identityId)
            .query((rs, row) -> new ProjectView(
                rs.getObject("id", UUID.class),
                rs.getObject("workspace_id", UUID.class),
                rs.getString("name"),
                ProjectRole.valueOf(rs.getString("effective_role"))
            ))
            .list();
    }

    public List<MemberView> listMembers(UUID workspaceId) {
        var members = new java.util.LinkedHashMap<UUID, MemberView>();
        jdbc.sql("""
            SELECT wm.identity_id, wm.role, pm.project_id, pm.role AS project_role
            FROM workspace_memberships wm
            LEFT JOIN project_memberships pm
              ON pm.workspace_id = wm.workspace_id AND pm.identity_id = wm.identity_id
            WHERE wm.workspace_id = :workspace
            ORDER BY wm.created_at, wm.identity_id
            """)
            .param("workspace", workspaceId)
            .query(rs -> {
                while (rs.next()) {
                    var id = rs.getObject("identity_id", UUID.class);
                    String role = rs.getString("role");
                    var member = members.computeIfAbsent(id,
                            key -> new MemberView(key, role, new java.util.HashMap<>()));
                    var project = rs.getObject("project_id", UUID.class);
                    if (project != null) {
                        member.projectRoles().put(project, ProjectRole.valueOf(rs.getString("project_role")));
                    }
                }
                return members;
            });
        return List.copyOf(members.values());
    }

    public int removeWorkspaceMember(
            UUID workspaceId, UUID identityId
    ) {
        return jdbc.sql("""
            DELETE FROM workspace_memberships
            WHERE workspace_id = :workspace
              AND identity_id = :identity
              AND role = 'MEMBER'
            """)
            .param("workspace", workspaceId)
            .param("identity", identityId)
            .update();
    }

    public int removeProjectMember(
            UUID projectId, UUID identityId
    ) {
        return jdbc.sql("""
            DELETE FROM project_memberships
            WHERE project_id = :project
              AND identity_id = :identity
            """)
            .param("project", projectId)
            .param("identity", identityId)
            .update();
    }

    public int changeProjectRole(
            UUID projectId,
            UUID identityId,
            ProjectRole role
    ) {
        return jdbc.sql("""
            UPDATE project_memberships
            SET role = :role
            WHERE project_id = :project
              AND identity_id = :identity
            """)
            .param("project", projectId)
            .param("identity", identityId)
            .param("role", role.name())
            .update();
    }
}