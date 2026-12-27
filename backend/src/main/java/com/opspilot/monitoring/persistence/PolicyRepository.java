package com.opspilot.monitoring.persistence;

import com.opspilot.monitoring.domain.MonitoringPolicy;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class PolicyRepository {

    private final JdbcClient jdbc;

    public PolicyRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record Endpoint(UUID id, String url) {}
    public record Claim(UUID serviceId, UUID claimId, String url) {}

    public List<Endpoint> endpoints(UUID serviceId) {
        return jdbc.sql("""
                SELECT id, url FROM approved_health_endpoints
                WHERE service_id = ? ORDER BY url
                """).param(serviceId).query(Endpoint.class).list();
    }

    public Endpoint approve(UUID projectId, UUID serviceId, String url) {
        return jdbc.sql("""
                INSERT INTO approved_health_endpoints(project_id, service_id, url)
                VALUES (?, ?, ?)
                ON CONFLICT (service_id, url) DO UPDATE SET approved_at = now()
                RETURNING id, url
                """).params(projectId, serviceId, url).query(Endpoint.class).single();
    }

    public void revoke(UUID serviceId, UUID endpointId) {
        jdbc.sql("DELETE FROM approved_health_endpoints WHERE service_id = ? AND id = ?")
                .params(serviceId, endpointId).update();
    }

    public Optional<MonitoringPolicy> find(UUID serviceId) {
        return jdbc.sql("""
                SELECT mode, enabled, endpoint_id, interval_seconds, failure_threshold, recovery_threshold
                FROM monitoring_policies WHERE service_id = ?
                """).param(serviceId).query(MonitoringPolicy.class).optional();
    }

    public void save(UUID serviceId, MonitoringPolicy policy) {
        jdbc.sql("""
                INSERT INTO monitoring_policies(service_id, mode, enabled, endpoint_id,
                        interval_seconds, failure_threshold, recovery_threshold)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (service_id) DO UPDATE SET
                    mode = excluded.mode, enabled = excluded.enabled, endpoint_id = excluded.endpoint_id,
                    interval_seconds = excluded.interval_seconds, failure_threshold = excluded.failure_threshold,
                    recovery_threshold = excluded.recovery_threshold, next_due_at = now(), claim_id = NULL
                """).params(serviceId, policy.mode().name(), policy.enabled(), policy.endpointId(),
                        policy.intervalSeconds(), policy.failureThreshold(), policy.recoveryThreshold()).update();
    }

    // A single autocommit statement leases one due row. Other instances skip locked rows.
    public Optional<Claim> claim() {
        return jdbc.sql("""
                WITH due AS (
                    SELECT p.service_id, e.url FROM monitoring_policies p
                    JOIN monitored_services s ON s.id = p.service_id
                    JOIN approved_health_endpoints e ON e.id = p.endpoint_id AND e.service_id = p.service_id
                    WHERE p.enabled AND p.mode = 'PULL' AND s.status = 'ACTIVE' AND p.next_due_at <= now()
                    ORDER BY p.next_due_at, p.service_id
                    LIMIT 1 FOR UPDATE OF p SKIP LOCKED
                )
                UPDATE monitoring_policies p
                SET claim_id = gen_random_uuid(), next_due_at = now() + interval '2 minutes'
                FROM due WHERE p.service_id = due.service_id
                RETURNING p.service_id, p.claim_id, due.url
                """).query(Claim.class).optional();
    }

    public boolean complete(Claim claim) {
        return jdbc.sql("""
                UPDATE monitoring_policies SET claim_id = NULL,
                    next_due_at = now() + interval_seconds * interval '1 second'
                WHERE service_id = ? AND claim_id = ? AND enabled AND mode = 'PULL'
                  AND next_due_at > clock_timestamp()
                """).params(claim.serviceId(), claim.claimId()).update() == 1;
    }

    public Optional<MonitoringPolicy> lockPush(UUID serviceId) {
        return jdbc.sql("""
                SELECT mode, enabled, endpoint_id, interval_seconds, failure_threshold, recovery_threshold
                FROM monitoring_policies WHERE service_id = ? AND mode = 'PUSH' AND enabled
                FOR UPDATE
                """).param(serviceId).query(MonitoringPolicy.class).optional();
    }
}
