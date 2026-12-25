CREATE TABLE service_health_monitors (

    service_id UUID PRIMARY KEY
        REFERENCES monitored_services(id),

    health_status VARCHAR(20)
        NOT NULL DEFAULT 'UNKNOWN',

    consecutive_failures INTEGER
        NOT NULL DEFAULT 0,

    consecutive_successes INTEGER
        NOT NULL DEFAULT 0,

    total_checks BIGINT NOT NULL DEFAULT 0,

    total_failed_checks BIGINT NOT NULL DEFAULT 0,

    last_checked_at TIMESTAMPTZ,

    last_latency_ms BIGINT,

    last_http_status INTEGER,

    last_outcome VARCHAR(20),

    outage_started_at TIMESTAMPTZ,

    last_recovered_at TIMESTAMPTZ,

    last_incident_id UUID
        REFERENCES incidents(id),

    CONSTRAINT chk_monitor_status
        CHECK (
            health_status IN ('UNKNOWN', 'UP', 'DOWN')
        ),

    CONSTRAINT chk_monitor_counters
        CHECK (
            consecutive_failures >= 0
            AND consecutive_successes >= 0
            AND total_checks >= 0
            AND total_failed_checks >= 0
            AND total_failed_checks <= total_checks
        ),

    CONSTRAINT chk_monitor_latency
        CHECK (
            last_latency_ms IS NULL
            OR last_latency_ms >= 0
        ),

    CONSTRAINT chk_monitor_outcome
        CHECK (
            last_outcome IS NULL
            OR last_outcome IN (
                'SUCCESS',
                'HTTP_ERROR',
                'TIMEOUT',
                'IO_ERROR'
            )
        )
);

CREATE INDEX idx_health_monitor_status
    ON service_health_monitors(health_status);

CREATE INDEX idx_health_monitor_incident
    ON service_health_monitors(last_incident_id);