CREATE TABLE integration_service_grants (
    client_id VARCHAR(128) NOT NULL,
    subject_id VARCHAR(255) NOT NULL,
    service_id UUID NOT NULL,

    granted_at TIMESTAMPTZ NOT NULL
        DEFAULT CURRENT_TIMESTAMP,

    PRIMARY KEY (
        client_id,
        subject_id,
        service_id
    ),

    CONSTRAINT fk_integration_grant_service
        FOREIGN KEY (service_id)
        REFERENCES monitored_services(id)
        ON DELETE CASCADE
);

CREATE INDEX idx_integration_grants_service
    ON integration_service_grants(service_id);