CREATE TABLE app_identities (
    id UUID PRIMARY KEY,
    issuer VARCHAR(512) NOT NULL,
    subject VARCHAR(255) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT uq_identity_issuer_subject
        UNIQUE (issuer, subject)
);

CREATE TABLE workspaces (
    id UUID PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE workspace_memberships (
    workspace_id UUID NOT NULL,
    identity_id UUID NOT NULL,
    role VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    PRIMARY KEY (workspace_id, identity_id),

    FOREIGN KEY (workspace_id)
        REFERENCES workspaces(id),

    FOREIGN KEY (identity_id)
        REFERENCES app_identities(id),

    CHECK (role IN ('ADMIN', 'MEMBER'))
);

CREATE INDEX idx_workspace_memberships_identity
    ON workspace_memberships(identity_id);

CREATE TABLE projects (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL,
    name VARCHAR(120) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    FOREIGN KEY (workspace_id)
        REFERENCES workspaces(id),

    UNIQUE (workspace_id, name),
    UNIQUE (workspace_id, id)
);

CREATE TABLE project_memberships (
    workspace_id UUID NOT NULL,
    project_id UUID NOT NULL,
    identity_id UUID NOT NULL,
    role VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    PRIMARY KEY (project_id, identity_id),

    FOREIGN KEY (workspace_id, project_id)
        REFERENCES projects(workspace_id, id),

    FOREIGN KEY (workspace_id, identity_id)
        REFERENCES workspace_memberships(
            workspace_id,
            identity_id
        ) ON DELETE CASCADE,

    CHECK (role IN ('ADMIN', 'ENGINEER', 'VIEWER'))
);

CREATE INDEX idx_project_memberships_identity
    ON project_memberships(identity_id);

CREATE TABLE invitations (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL,
    project_id UUID NOT NULL,
    email VARCHAR(320) NOT NULL,
    project_role VARCHAR(20) NOT NULL,
    token_hash CHAR(64) NOT NULL UNIQUE,
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at TIMESTAMPTZ NOT NULL,
    accepted_at TIMESTAMPTZ,
    accepted_by UUID,
    revoked_at TIMESTAMPTZ,

    FOREIGN KEY (workspace_id, project_id)
        REFERENCES projects(workspace_id, id),

    FOREIGN KEY (created_by)
        REFERENCES app_identities(id),

    FOREIGN KEY (accepted_by)
        REFERENCES app_identities(id),

    CHECK (project_role IN ('ADMIN', 'ENGINEER', 'VIEWER')),
    CHECK (expires_at > created_at),
    CHECK ((accepted_at IS NULL) = (accepted_by IS NULL)),
    CHECK (accepted_at IS NULL OR revoked_at IS NULL)
);

CREATE INDEX idx_invitations_workspace
    ON invitations(workspace_id);