CREATE TABLE project_ai_settings (
    project_id UUID PRIMARY KEY REFERENCES projects(id) ON DELETE CASCADE,
    provider VARCHAR(16) NOT NULL CHECK (provider IN ('RULES', 'OLLAMA', 'OPENAI')),
    model VARCHAR(128),
    encrypted_key BYTEA,
    CHECK ((provider = 'OPENAI') = (encrypted_key IS NOT NULL)),
    CHECK ((provider = 'RULES') = (model IS NULL))
);
