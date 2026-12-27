package com.opspilot.investigation.application;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.opspilot.investigation.infrastructure.ProviderCredentials;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
public class ProviderSettings {
    public enum Provider { RULES, OLLAMA, OPENAI }

    public record View(Provider provider, String model, boolean credentialConfigured) {}

    public record Selection(Provider provider, String model,
                            @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) String apiKey) {
        @Override
        public String toString() {
            return "Selection[provider=" + provider + "]";
        }
    }

    private final JdbcClient jdbc;
    private final ProviderCredentials credentials;
    private final boolean allowOpenAI;

    public ProviderSettings(JdbcClient jdbc, ProviderCredentials credentials,
                            @Value("${opspilot.ai.allow-openai:false}") boolean allowOpenAI) {
        this.jdbc = jdbc;
        this.credentials = credentials;
        this.allowOpenAI = allowOpenAI;
    }

    public View get(UUID project) {
        return jdbc.sql("""
                SELECT provider, model, encrypted_key IS NOT NULL AS credential_configured
                FROM project_ai_settings WHERE project_id = ?
                """).param(project).query(View.class).optional().orElse(new View(null, null, false));
    }

    public void save(UUID project, Selection selection) {
        var provider = selection.provider();
        String model = selection.model();
        String secret = selection.apiKey();
        if (provider == null || (provider == Provider.RULES ? model != null
                : model == null || !model.matches("[A-Za-z0-9][A-Za-z0-9._:/-]{0,127}"))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid provider or model");
        }
        byte[] encrypted = null;
        if (provider == Provider.OPENAI) {
            requireOpenAI();
            if (secret == null || !secret.matches("[!-~]{1,512}")) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A provider key is required");
            }
            encrypted = credentials.seal(project, model, secret);
        } else if (secret != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This provider takes no credentials");
        }

        jdbc.sql("""
                INSERT INTO project_ai_settings(project_id, provider, model, encrypted_key)
                VALUES (?, ?, ?, ?)
                ON CONFLICT (project_id) DO UPDATE SET provider = excluded.provider,
                    model = excluded.model, encrypted_key = excluded.encrypted_key
                """).params(project, provider.name(), model, encrypted).update();
    }

    public void reset(UUID project) {
        jdbc.sql("DELETE FROM project_ai_settings WHERE project_id = ?").param(project).update();
    }

    // Missing settings preserve the operator's existing deployment mode.
    public Selection resolve(UUID project) {
        return jdbc.sql("""
                SELECT provider, model, encrypted_key FROM project_ai_settings WHERE project_id = ?
                """).param(project).query((row, index) -> {
                    Provider provider = Provider.valueOf(row.getString("provider"));
                    String model = row.getString("model");
                    String secret = null;
                    if (provider == Provider.OPENAI) {
                        requireOpenAI();
                        secret = credentials.open(project, model, row.getBytes("encrypted_key"));
                    }
                    return new Selection(provider, model, secret);
                }).optional().orElse(null);
    }

    private void requireOpenAI() {
        if (!allowOpenAI) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "External AI is disabled");
        }
    }
}
