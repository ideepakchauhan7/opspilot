# Monitoring and machine integrations

## Upgrade an existing installation

Start the new backend against the existing database after taking the usual backup. Flyway applies V7 on startup. It adds service policies, approved endpoints and event IDs. Existing grants, health history, thresholds from deployment configuration, migrations V1–V6 and incident records survive the upgrade. A service with an explicit policy uses that policy even if disabled. This prevents a legacy YAML target from silently resuming when a project pauses monitoring.

The HTTP API uses one policy per service. Choose PULL for checks initiated by OpsPilot or PUSH for an agent that runs close to a private service. Using both at once could count a failure twice. Both paths call the existing HealthMonitor and IncidentService. An outage creates one incident. Recovery updates health and leaves incident resolution to an engineer. Updates preserve the existing health history and consecutive counts.

## Configure a service

Use the dashboard user's bearer token and the `X-OpsPilot-Project` UUID header. Policy administration requires the admin realm role and project ADMIN membership. Health reads require at least VIEWER membership. The server verifies the service belongs to the selected project. All paths below are relative to `/api/v1`.

For service `{id}`, use `/services/{id}/monitoring` as the settings path. GET returns the policy, endpoint approvals and integration grants. A missing policy means the deployment's legacy configuration applies. Send JSON with `Content-Type: application/json`.

1. For pull monitoring, POST to the settings path plus `/endpoints` with `{"url":"https://status.example.com/health"}`. Use a real health route you administer. Save the returned endpoint UUID.
2. PUT the following document to the settings path. Replace the example ID with the approved endpoint UUID. A successful update returns 204. To pause checks, send the complete policy with `enabled` set to false.

```json
{
  "mode": "PULL",
  "enabled": true,
  "endpointId": "00000000-0000-0000-0000-000000000003",
  "intervalSeconds": 30,
  "failureThreshold": 3,
  "recoveryThreshold": 2
}
```

3. Set intervals between 5 and 86400 seconds and thresholds between 1 and 20. Three consecutive failures with these settings open an incident. Two subsequent successes recover the service. A success breaks a failure streak and vice versa. GET `/monitoring/{id}` for health, or `/monitoring?page=0&size=20` for project health.
4. To withdraw an approval, first switch the policy to a different endpoint or PUSH. DELETE the settings path plus `/endpoints/{endpointId}`. A referenced endpoint returns 409.

### How polling works

Set `OPSPILOT_MONITORING_ENABLED=true` for a backend worker. In an isolated Compose installation, append `-f compose.monitoring.yml` to the existing Compose file arguments before `up -d --build`. This explicit override enables polling and attaches only the backend to an outbound bridge. The standard install keeps internal networks isolated. PUSH works with polling disabled.

The scheduler uses four workers by default. Each worker claims one due, enabled policy for an active service. PostgreSQL skips rows already locked by other workers. A claim expires after two minutes so another worker can retry after a crash. HTTP runs outside the database transaction. Completion checks the claim ID before recording results, so replacing a policy discards obsolete work. The interval starts at completion. Queueing and the polling cadence can add delay.

Approval pins the full URL to one service. The probe accepts HTTP on 80 and HTTPS on 443 with a DNS hostname and plain path. It rejects literal IPs, credentials, fragments and query strings. The connection resolver checks every DNS answer and rejects mixed public/private answers before opening a socket. Redirects are disabled. A blocked DNS answer produces an I/O failure. Approval validates syntax, while address checks run when connecting. Deployment-controlled YAML targets retain access to private networks for existing installations and the demo. Use PUSH when the service is internal.

## Provision a sender

On a trusted administrator machine with Python 3, use the Keycloak origin and a new client ID. Obtain a short-lived admin token with permission to manage the realm's clients, roles and service accounts. The script prompts privately for the token. Use an HTTPS admin origin or a loopback port forward with access to Keycloak's admin routes.

```sh
python3 scripts/provision_integration.py https://auth.example.com checkout-agent
```

This creates a confidential client and service account in the existing OpsPilot realm. It assigns the integration role and scopes the token to the API. The command prints the client ID and service-account subject. Obtain the client secret in Keycloak under Clients → checkout-agent → Credentials and supply it only to the sender at runtime. Use a separate client for each independent sender. The script refuses to replace an existing client.

1. PUT the settings path plus `/grants` with the actual values returned by the script. To revoke the grant, repeat with `granted` set to false. The next request checks the grant even if the access token is still valid.

```json
{"clientId":"checkout-agent","subjectId":"<service-account UUID>","granted":true}
```

2. PUT the settings path with this policy. PUSH uses the sender's cadence. The interval is required for the policy format. A silent sender generates no observation.

```json
{"mode":"PUSH","enabled":true,"intervalSeconds":30,"failureThreshold":3,"recoveryThreshold":2}
```

3. The sender requests an OAuth token with `grant_type=client_credentials` at `/realms/opspilot/protocol/openid-connect/token` on the Keycloak origin. Use its client ID and secret for client authentication. Use the returned access token as a bearer token on GET `/integrations/services/{id}/access` and POST `/integrations/services/{id}/events`. The API verifies the JWT, integration role, matching azp and client_id, service account subject, grant and active service. The service UUID determines project ownership.
4. POST an observation using a fresh event UUID and current UTC time for each check. Replace the placeholders below before sending.

```json
{
  "eventId": "<UUID>",
  "checkedAt": "<ISO-8601 UTC timestamp>",
  "outcome": "HTTP_ERROR",
  "httpStatus": 503,
  "latencyMs": 12
}
```

SUCCESS requires a 2xx code. HTTP_ERROR requires a non-2xx code. Omit httpStatus for IO_ERROR or TIMEOUT. Use 0–3600000 milliseconds for latency. Events older than 24 hours or from the future are rejected. Keep clocks synchronized. Preserve the ID across retries. The first payload for a service, client, subject and event ID wins. A retry returns `duplicate: true`. The monitor ignores observations at or before the latest recorded time. PostgreSQL commits the event ID, observation and incident together. Failures roll back all three. Event IDs persist across restarts and revocation, so allow for growth of the event table.

## Repeat local verification

From the repository root, run these commands with a local Docker daemon, JDK 21 or newer, Maven and Python 3. The opt-in smoke test requires the exact Keycloak and PostgreSQL images in the test to be available locally and uses the newly packaged JAR.

```sh
mvn -f backend/pom.xml clean verify
python3 -m unittest scripts.tests.test_prepare_install
TEST_KEYCLOAK=1 python3 -m unittest scripts.tests.test_integration_client
```

The smoke test creates a separate realm and PostgreSQL container, seeds a test service, obtains a client-credentials token and posts the same failure twice. It checks the ungranted response and counts incidents in the disposable database. The Java suite exercises policy changes, grant administration, health transitions, SSRF checks, worker concurrency and project access.
