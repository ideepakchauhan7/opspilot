# Troubleshooting

## Setup stops before launch

An existing `.env.install.local`, `.env.install.server` or generated directory indicates an installation already exists. Reuse its environment and Compose arguments. The installer also reports exported variables that would override generated credentials. Unset the reported names before a fresh setup. Preserve the original encryption key and database passwords for an existing installation.

The printed Compose command can retry failed builds. Inspect service status and logs using the same environment file, Compose project name and file arguments as the installation. Avoid copying credentials into support messages.

## Sign-in or dashboard access fails

Confirm that application and authentication origins match generated runtime configuration and the Keycloak redirect URI. Local setup uses localhost on ports 8088 and 8080. A server requires separate HTTPS origins and reachable authentication routes.

The application account is opspilot-admin. Its first password is FIRST_ADMIN_PASSWORD, and first login requires a password change. install-admin is the Keycloak management account. A team member needs a Keycloak dashboard role and application project membership. An invitation requires the account's verified email. The public gateway blocks the admin console.

If an API request fails, use the response request ID when examining backend logs. A 401 indicates missing or invalid authentication. A 403 indicates insufficient permissions. A 404 can mean a project or resource is outside the caller's membership. Incident API requests require X-OpsPilot-Project.

## No health observations appear

Select the intended project and service. Confirm that the policy is enabled and the service active. For PULL, enable scheduling and check outbound connectivity, URL approval and DNS restrictions. For PUSH, check the grant's client ID and subject, token audience and claims, and the enabled PUSH policy. A service appears in Monitoring after its first observation. Sending no events leaves health without new observations.

## AI returns a fallback or 503

A fallback warning indicates a provider problem or invalid model response. Check the exact approved local model, AI service configuration and operator-controlled network access. A 503 may indicate a disabled AI service, missing encryption material or disabled external-provider access. Keep original AI_ENCRYPTION_KEY values across restarts. Review the AI provider guide before replacing credentials.

## Upgrade or migration fails

Keep database volumes, the original environment and the Compose project name. A versioned extraction directory changes Compose's default project name, so pass the original name explicitly when upgrading. Check bind-mount paths before starting the new version.

A Flyway checksum error requires comparing deployed migration files with recorded history. Preserve the database and investigate the difference before changing migration history. A fresh test database passing its migrations does not establish that an existing database can upgrade successfully.
