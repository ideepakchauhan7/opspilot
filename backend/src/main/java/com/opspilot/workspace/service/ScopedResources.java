package com.opspilot.workspace.service;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Component
public class ScopedResources {

    private final JdbcClient jdbc;

    public ScopedResources(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void requireService(UUID projectId, UUID serviceId) {
        boolean exists = jdbc.sql("""
            SELECT EXISTS (
                SELECT 1
                FROM monitored_services
                WHERE project_id = :project
                  AND id = :id
            )
            """)
            .param("project", projectId)
            .param("id", serviceId)
            .query(Boolean.class)
            .single();

        requireExists(exists);
    }

    public void requireIncident(UUID projectId, UUID incidentId) {
        boolean exists = jdbc.sql("""
            SELECT EXISTS (
                SELECT 1
                FROM incidents
                WHERE project_id = :project
                  AND id = :id
            )
            """)
            .param("project", projectId)
            .param("id", incidentId)
            .query(Boolean.class)
            .single();

        requireExists(exists);
    }

    private void requireExists(boolean exists) {
        if (!exists) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Resource not found"
            );
        }
    }
}