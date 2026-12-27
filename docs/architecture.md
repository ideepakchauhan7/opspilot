# Architecture

The Caddy gateway serves the React dashboard and proxies API traffic to the Java backend. Keycloak authenticates browser users with Authorization Code and PKCE. The backend validates bearer tokens and applies realm roles together with workspace and project membership.

PostgreSQL stores the service registry, dependency edges, monitoring policies, endpoint approvals, machine grants, health observations, incidents and AI settings. Flyway applies versioned schema changes at backend startup. Preserve migration history and existing volumes when upgrading.

## Monitoring to incident

A pull worker claims a due policy in PostgreSQL, makes a bounded HTTP request and records the observation. A push sender submits an authenticated, deduplicated event. Both enter the existing health state machine. Thresholds control outage and recovery transitions. An outage creates an incident with a downstream impact snapshot. Recovery updates health, and an engineer acknowledges and resolves the incident.

## Investigation

The backend gathers bounded evidence for an authorized incident. It calls the internal FastAPI service using a separate token. The service runs deterministic rules or the selected model adapter. It validates that returned claims cite supplied evidence. The backend validates the response before returning analysis and evidence to the dashboard.

## Installation boundaries

Compose places application, authentication and identity services on separate networks. PostgreSQL and internal AI routes have no public gateway routes. The public Keycloak route exposes realm authentication endpoints. Management endpoints remain restricted. The monitoring override adds backend egress for public checks.

The public product website is a separate static output under website/dist. It contains documentation and optional verified release downloads. Its build takes an explicit list of inputs, so private installation environment files and generated realms are outside its source set.
