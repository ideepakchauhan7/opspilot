package com.opspilot.integration.infrastructure;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public class IntegrationGrantRepository {

    private final JdbcClient jdbcClient;

    public IntegrationGrantRepository(
            JdbcClient jdbcClient
    ) {
        this.jdbcClient = jdbcClient;
    }

    public record Grant(UUID serviceId, String clientId, String subjectId) {}

    public java.util.List<Grant> list(UUID serviceId) {
        return jdbcClient.sql("""
                SELECT service_id, client_id, subject_id FROM integration_service_grants
                WHERE service_id = ? ORDER BY client_id, subject_id
                """).param(serviceId).query(Grant.class).list();
    }

    public void setGrant(UUID serviceId, String clientId, String subjectId, boolean granted) {
        String sql = granted
                ? "INSERT INTO integration_service_grants(service_id, client_id, subject_id) VALUES (?, ?, ?) ON CONFLICT DO NOTHING"
                : "DELETE FROM integration_service_grants WHERE service_id = ? AND client_id = ? AND subject_id = ?";
        jdbcClient.sql(sql).params(serviceId, clientId, subjectId).update();
    }

    public boolean remember(UUID serviceId, String clientId, String subjectId, UUID eventId) {
        return jdbcClient.sql("""
                INSERT INTO integration_health_events(service_id, client_id, subject_id, event_id)
                VALUES (?, ?, ?, ?) ON CONFLICT DO NOTHING
                """).params(serviceId, clientId, subjectId, eventId).update() == 1;
    }

    public boolean hasActiveGrant(
            String clientId,
            String subjectId,
            UUID serviceId
    ) {
        return Boolean.TRUE.equals(
            jdbcClient.sql("""
                SELECT EXISTS (
                    SELECT 1
                    FROM integration_service_grants g
                    JOIN monitored_services s
                      ON s.id = g.service_id
                    WHERE g.client_id = :clientId
                      AND g.subject_id = :subjectId
                      AND g.service_id = :serviceId
                      AND s.status = 'ACTIVE'
                      FOR SHARE OF g, s
                )
                """)
                .param("clientId", clientId)
                .param("subjectId", subjectId)
                .param("serviceId", serviceId)
                .query(Boolean.class)
                .single()
        );
    }
}