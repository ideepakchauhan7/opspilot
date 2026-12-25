CREATE TABLE approved_health_endpoints (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id UUID NOT NULL,
    service_id UUID NOT NULL,
    url VARCHAR(1024) NOT NULL,
    approved_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    FOREIGN KEY (project_id, service_id) REFERENCES monitored_services(project_id, id),
    UNIQUE (service_id, url),
    UNIQUE (service_id, id)
);

CREATE TABLE monitoring_policies (
    service_id UUID PRIMARY KEY REFERENCES monitored_services(id),
    mode VARCHAR(8) NOT NULL CHECK (mode IN ('PULL', 'PUSH')),
    enabled BOOLEAN NOT NULL,
    endpoint_id UUID,
    interval_seconds INTEGER NOT NULL CHECK (interval_seconds BETWEEN 5 AND 86400),
    failure_threshold INTEGER NOT NULL CHECK (failure_threshold BETWEEN 1 AND 20),
    recovery_threshold INTEGER NOT NULL CHECK (recovery_threshold BETWEEN 1 AND 20),
    next_due_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    claim_id UUID,
    FOREIGN KEY (service_id, endpoint_id) REFERENCES approved_health_endpoints(service_id, id),
    CHECK ((mode = 'PULL') = (endpoint_id IS NOT NULL))
);

CREATE INDEX idx_due_policies ON monitoring_policies(next_due_at, service_id)
    WHERE enabled AND mode = 'PULL';

CREATE TABLE integration_health_events (
    client_id VARCHAR(128) NOT NULL,
    subject_id VARCHAR(255) NOT NULL,
    service_id UUID NOT NULL REFERENCES monitored_services(id),
    event_id UUID NOT NULL,
    received_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (service_id, client_id, subject_id, event_id)
);
