CREATE TABLE incidents (

    id UUID PRIMARY KEY,

    root_service_id UUID NOT NULL
        REFERENCES monitored_services(id),

    title VARCHAR(200) NOT NULL,

    description VARCHAR(2000) NOT NULL,

    severity VARCHAR(20) NOT NULL,

    status VARCHAR(20) NOT NULL DEFAULT 'OPEN',

    created_at TIMESTAMPTZ NOT NULL,

    updated_at TIMESTAMPTZ NOT NULL,

    acknowledged_at TIMESTAMPTZ,

    resolved_at TIMESTAMPTZ,

    resolution_note VARCHAR(2000),

    version BIGINT NOT NULL DEFAULT 0,

    CONSTRAINT chk_incident_severity
        CHECK (severity IN ('SEV1', 'SEV2', 'SEV3', 'SEV4')),

    CONSTRAINT chk_incident_status
        CHECK (status IN ('OPEN', 'ACKNOWLEDGED', 'RESOLVED')),

    CONSTRAINT chk_incident_title
        CHECK (length(trim(title)) > 0),

    CONSTRAINT chk_incident_lifecycle
        CHECK (
            (
                status = 'OPEN'
                AND acknowledged_at IS NULL
                AND resolved_at IS NULL
                AND resolution_note IS NULL
            )
            OR
            (
                status = 'ACKNOWLEDGED'
                AND acknowledged_at IS NOT NULL
                AND resolved_at IS NULL
                AND resolution_note IS NULL
            )
            OR
            (
                status = 'RESOLVED'
                AND acknowledged_at IS NOT NULL
                AND resolved_at IS NOT NULL
                AND resolution_note IS NOT NULL
                AND length(trim(resolution_note)) > 0
            )
        ),

    CONSTRAINT chk_incident_timestamps
        CHECK (
            updated_at >= created_at
            AND (
                acknowledged_at IS NULL
                OR acknowledged_at >= created_at
            )
            AND (
                resolved_at IS NULL
                OR resolved_at >= acknowledged_at
            )
        )
);


CREATE TABLE incident_impacted_services (

    incident_id UUID NOT NULL
        REFERENCES incidents(id) ON DELETE CASCADE,

    service_id UUID NOT NULL
        REFERENCES monitored_services(id),

    PRIMARY KEY (incident_id, service_id)
);


CREATE INDEX idx_incidents_status_created
    ON incidents(status, created_at DESC);

CREATE INDEX idx_incidents_root_service
    ON incidents(root_service_id);

CREATE INDEX idx_incident_impacted_service
    ON incident_impacted_services(service_id);