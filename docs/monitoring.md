# Monitoring and push integrations

Each service belongs to a project. Monitoring policies live in PostgreSQL and reuse the health state machine and incident engine. Consecutive failures open an incident after the configured threshold. Consecutive successes recover health. An engineer resolves the incident separately.

## Pull checks

In Services, select a service and open Monitoring settings. Approve the complete health URL, select PULL, choose the endpoint, enable the policy and save. Supported intervals are 5–86400 seconds. Failure and recovery thresholds each range from 1 to 20.

Approved endpoints use HTTP on port 80 or HTTPS on 443, a DNS hostname and a plain path. Query strings, credentials, literal IPs and redirects are blocked. The connection resolver rejects private or restricted addresses, including mixed public/private DNS answers. Private targets can report through PUSH. Existing deployment-controlled YAML targets use the operator's network permissions.

Enable the backend scheduler with the monitoring Compose override. Add `-f compose.monitoring.yml` to the existing installation command before `up -d --build`. Keep the original environment file, Compose project name and local/server override arguments. The override enables monitoring and gives the backend outbound connectivity for public targets.

Four workers run by default. PostgreSQL claims due policies using row locks and SKIP LOCKED. Network checks run outside the transaction. A claim expires after two minutes. Completion checks its identifier and expiry, so a replaced policy or expired claim cannot apply an old result. Intervals start after completion and may include scheduling delay.

A saved disabled policy pauses monitoring even if legacy deployment configuration contains the service. The settings API exposes the policy, approved endpoints and machine grants to authorized project admins.

## Push senders

Provision a confidential Keycloak client using a trusted administrator connection.

```sh
python3 scripts/provision_integration.py https://auth.example.org checkout-agent
```

The script privately prompts for an administrator bearer token. It creates a service account with the integration role and API audience and returns the client ID and subject ID. Obtain the client secret through trusted Keycloak administration and supply it to the sender at runtime. The public gateway blocks Keycloak admin routes.

In Services, grant that client ID and subject access to the selected service and save an enabled PUSH policy. The sender obtains a token at the Keycloak realm's `/protocol/openid-connect/token` endpoint with `grant_type=client_credentials`. It sends the resulting bearer token to `POST /api/v1/integrations/services/{serviceId}/events`.

Each event has the following shape. Replace the ID and timestamp with a fresh UUID and current UTC time.

```json
{
  "eventId": "<UUID>",
  "checkedAt": "<ISO-8601 UTC timestamp>",
  "outcome": "HTTP_ERROR",
  "httpStatus": 503,
  "latencyMs": 12
}
```

SUCCESS requires a 2xx status. HTTP_ERROR requires a non-2xx status between 100 and 599. Omit httpStatus for IO_ERROR or TIMEOUT. Latency must be 0–3600000 milliseconds. Events from the future or more than 24 hours old are rejected. Synchronize the sender's clock.

Keep the event ID across retries. Deduplication is scoped to service, client and subject. The first accepted event returns duplicate=false. A repeated event returns duplicate=true. Recording the event ID, health transition and incident occurs in one transaction. Older observations cannot replace newer health state. Event IDs persist and need disk capacity as traffic grows. A silent push sender generates no observation.

## Access and API responses

Human monitoring administration requires realm ADMIN and project ADMIN. Send the user's bearer token and `X-OpsPilot-Project` header to `/api/v1/services/{serviceId}/monitoring`. GET reads settings, PUT replaces the complete policy, POST `/endpoints` approves a URL, DELETE `/endpoints/{endpointId}` revokes an unused endpoint, and PUT `/grants` sets clientId, subjectId and granted.

The machine API verifies token issuer, audience, integration role, matching azp and client_id, subject, service grant and active service status. A user token cannot act as a sender. Revoking the database grant affects the next request. No project header is needed for machine events because the granted service determines ownership.

A 401 response means authentication failed. A 403 indicates insufficient authorization or a missing grant. Invalid payloads return 400. A disabled push policy returns 409. An endpoint still referenced by a pull policy also returns 409 on revocation.
