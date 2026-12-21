CREATE TABLE monitored_services (

    id UUID PRIMARY KEY,

    service_key VARCHAR(63) NOT NULL,

    display_name VARCHAR(150) NOT NULL,

    environment VARCHAR(20) NOT NULL,

    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',

    created_at TIMESTAMPTZ NOT NULL
        DEFAULT CURRENT_TIMESTAMP,

    updated_at TIMESTAMPTZ NOT NULL
        DEFAULT CURRENT_TIMESTAMP,

    version BIGINT NOT NULL DEFAULT 0,

    CONSTRAINT uq_service_key_environment
        UNIQUE (service_key, environment),

    CONSTRAINT ck_service_key
        CHECK (service_key ~ '^[a-z][a-z0-9-]{0,62}$'),

    CONSTRAINT ck_service_display_name
        CHECK (length(trim(display_name)) > 0),

    CONSTRAINT ck_service_environment
        CHECK (
            environment IN (
                'DEVELOPMENT',
                'STAGING',
                'PRODUCTION'
            )
        ),

    CONSTRAINT ck_service_status
        CHECK (
            status IN ('ACTIVE', 'INACTIVE')
        ),

    CONSTRAINT ck_service_version
        CHECK (version >= 0)
);


CREATE TABLE service_dependencies (

    consumer_service_id UUID NOT NULL,

    provider_service_id UUID NOT NULL,

    created_at TIMESTAMPTZ NOT NULL
        DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_service_dependencies
        PRIMARY KEY (
            consumer_service_id,
            provider_service_id
        ),

    CONSTRAINT fk_dependency_consumer
        FOREIGN KEY (consumer_service_id)
        REFERENCES monitored_services(id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_dependency_provider
        FOREIGN KEY (provider_service_id)
        REFERENCES monitored_services(id)
        ON DELETE RESTRICT,

    CONSTRAINT ck_dependency_not_self
        CHECK (
            consumer_service_id <> provider_service_id
        )
);


CREATE INDEX idx_dependencies_provider
    ON service_dependencies(provider_service_id);