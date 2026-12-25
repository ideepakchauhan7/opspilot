ALTER TABLE monitored_services ADD COLUMN project_id UUID REFERENCES projects(id);

-- Keep existing services together without granting any workspace membership.
DO $$
DECLARE
    legacy_workspace UUID := gen_random_uuid();
    legacy_project UUID := gen_random_uuid();
BEGIN
    IF EXISTS (SELECT 1 FROM monitored_services) THEN
        INSERT INTO workspaces (id, name) VALUES (legacy_workspace, 'Legacy workspace');
        INSERT INTO projects (id, workspace_id, name)
        VALUES (legacy_project, legacy_workspace, 'Legacy services');
        UPDATE monitored_services SET project_id = legacy_project;
    END IF;
END $$;

ALTER TABLE monitored_services
    ALTER COLUMN project_id SET NOT NULL,
    DROP CONSTRAINT uq_service_key_environment,
    ADD CONSTRAINT uq_project_service_key_environment UNIQUE (project_id, service_key, environment),
    ADD CONSTRAINT uq_project_service UNIQUE (project_id, id);

ALTER TABLE service_dependencies ADD COLUMN project_id UUID;
UPDATE service_dependencies d SET project_id = s.project_id
FROM monitored_services s WHERE s.id = d.consumer_service_id;

ALTER TABLE service_dependencies
    ALTER COLUMN project_id SET NOT NULL,
    ADD FOREIGN KEY (project_id, consumer_service_id) REFERENCES monitored_services(project_id, id),
    ADD FOREIGN KEY (project_id, provider_service_id) REFERENCES monitored_services(project_id, id);

ALTER TABLE incidents ADD COLUMN project_id UUID;
UPDATE incidents i SET project_id = s.project_id
FROM monitored_services s WHERE s.id = i.root_service_id;

ALTER TABLE incidents
    ALTER COLUMN project_id SET NOT NULL,
    ADD FOREIGN KEY (project_id, root_service_id) REFERENCES monitored_services(project_id, id);

CREATE INDEX idx_incidents_project ON incidents(project_id);

-- Derive ownership for both JPA and direct SQL inserts.
CREATE FUNCTION assign_service_project() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    service_id UUID;
BEGIN
    IF TG_TABLE_NAME = 'incidents' THEN
        service_id := NEW.root_service_id;
    ELSE
        service_id := NEW.consumer_service_id;
    END IF;
    SELECT s.project_id INTO STRICT NEW.project_id FROM monitored_services s WHERE s.id = service_id;
    RETURN NEW;
END $$;

CREATE TRIGGER incident_project BEFORE INSERT OR UPDATE OF root_service_id ON incidents
    FOR EACH ROW EXECUTE FUNCTION assign_service_project();

CREATE TRIGGER dependency_project BEFORE INSERT OR UPDATE OF consumer_service_id ON service_dependencies
    FOR EACH ROW EXECUTE FUNCTION assign_service_project();
