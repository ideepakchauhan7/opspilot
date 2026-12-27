# Guided installation and dashboard

OpsPilot uses Docker Compose, PostgreSQL and Keycloak. Run commands from the checkout root with Python 3, Docker Engine and the Compose plugin installed. The host needs outbound access to obtain container images and build dependencies. Rules-based investigation is the default and requires no AI account.

## Fresh installation

Run the installer for loopback access on a workstation.

```sh
python3 scripts/install.py --start
```

Enter the first administrator's email when prompted. The installer writes a private `.env.install.local` file with mode 0600 and prepares the realm and browser runtime configuration under `infrastructure/generated/local`. It generates independent database passwords, a Keycloak management password, an internal AI token, an AI encryption key and a temporary OpsPilot password. Secret values stay out of command output and the generated browser JSON. Exported installation variables cause setup to stop before writing credentials because Compose gives shell variables precedence over its environment file.

For a server, point two DNS names to the host, make ports 80 and 443 reachable, and run the following command. Enter separate HTTPS origins for the application and authentication service.

```sh
python3 scripts/install.py --server --start
```

Caddy obtains certificates for the server origins. Server DNS, public certificate issuance and firewall configuration need verification on the deployment host.

Omit `--start` to generate files and inspect configuration before launching. The installer prints the Compose command for starting or retrying the installation. An existing environment file or generated directory stops fresh setup. Keep the original credentials when restarting an existing database. A failed build can be retried with the printed Compose command. Run commands with the same Compose project name and file arguments so they address the intended volumes.

Open `http://localhost:8088` for local setup, or the application origin for a server. Sign in as `opspilot-admin` using `FIRST_ADMIN_PASSWORD` from the private environment file. Keycloak requires a password change. The separate Keycloak management account is `install-admin`, with `KEYCLOAK_ADMIN_PASSWORD`. The public gateway blocks its admin console. Access realm administration through a trusted administrator connection to Keycloak.

Back up the private environment file separately from the database. It contains the encryption key needed for stored AI credentials. Store it with access restricted to the operator.

## First project

After signing in, create a workspace and then a project. OpsPilot opens Services for a new project. Register a service using its display name and a lowercase key such as `checkout-api`. The environment selector determines whether it is registered for production, staging or development.

Select the service to inspect its UUID, direct providers, direct consumers and potential downstream impact. An authorized administrator can add a provider using another service's UUID in the same project. The server validates ownership and dependency constraints.

Configure checks in the selected service's Monitoring settings. For pull monitoring, approve a public health URL and select it in a PULL policy. For a private service, use PUSH and grant its Keycloak service account access using the client ID and subject ID. Set failure and recovery thresholds, enable the policy and save. Pull scheduling also requires a worker enabled through the installation's monitoring configuration. `compose.monitoring.yml` supplies the existing outbound-network override. Push observations work independently of the pull scheduler.

Monitoring shows observations after the first check or push event. Overview and Monitoring refresh every 15 seconds. Counts use server pagination totals. The health breakdown describes the loaded page of observations.

## Roles and team access

Keycloak realm roles and OpsPilot project membership both apply. The dashboard shows controls according to both checks, and the backend authorizes requests independently.

| Action | Required access |
| --- | --- |
| View services, incidents and health | A dashboard realm role and at least project VIEWER |
| Create, acknowledge, resolve and investigate incidents | Realm ENGINEER or ADMIN and project ENGINEER or ADMIN |
| Register services and connect dependencies | Realm ADMIN and project ENGINEER or ADMIN |
| Change monitoring policies, endpoints, grants and AI settings | Realm ADMIN and project ADMIN |
| Create a workspace | Realm ADMIN |
| Create projects, invite members and manage memberships | Workspace ADMIN |

Workspace admins inherit admin access to their projects. Workspace members receive explicit project roles. In Workspace, an admin can inspect members' project roles, change them, remove project access or remove a member from the workspace. Workspace admin removal is restricted by the existing backend rules.

Create each team member's Keycloak account through trusted realm administration and assign the appropriate dashboard realm role. Invitations grant application membership to an existing authenticated identity. Use the verified email from that identity when generating an invitation. Share the one-time token privately, and have the member paste it into Join a workspace. The dashboard shows the invitation ID and expiry so an admin can revoke it. Tokens are kept in page memory and disappear when hidden or the page closes. Email verification follows your Keycloak administration process.

Incidents provides filters, pagination, an impact snapshot, acknowledgment, resolution notes and evidence-based investigation. AI settings configures RULES, operator-approved OLLAMA or explicitly enabled OPENAI. Stored API keys are represented by a configured flag. Enter a replacement key when saving an OpenAI setting. The operator controls model availability and outbound AI access.

## Upgrading an existing installation

Keep the original environment, database volumes and encryption key. Build and restart using the installation's existing Compose arguments. Deploy the Python service before the backend when adopting project AI settings. The frontend now opens the dashboard after Keycloak login.

Incident API clients must send `X-OpsPilot-Project` on list, create, detail, acknowledgment, resolution and investigation requests. The server checks project permission and service or incident ownership. Listing filters are applied inside the project query. Browser project switching clears page state and aborts requests from the previous page.

## Verification

Run backend integration tests with Docker available, and build and lint the dashboard.

```sh
mvn -f backend/pom.xml verify
npm --prefix frontend run lint
npm --prefix frontend run build
python3 -m unittest discover -s scripts/tests
```

Browser checks require a locally installed Playwright Node package and Chromium. Run `node tests/dashboard.mjs` from `frontend`, using `NODE_PATH` if Playwright is installed outside that directory. Set `CHROME_PATH` to use an existing Chrome executable. The dashboard test substitutes Keycloak and API responses and exercises admin, engineer and viewer controls, project switching, onboarding and a mobile viewport.

With the Keycloak image referenced by `compose.install.yml` already present, run `TEST_INSTALL_LOGIN=1 python3 -m unittest scripts.tests.test_install` from the repository root, passing the same browser environment variables. This starts a disposable loopback-only Keycloak container, imports the first admin, completes a browser password change and checks the authorization-code token's role and audience. It removes the container afterward.

The separately opt-in integration sender test uses `TEST_KEYCLOAK=1`. Ordinary test discovery skips these Docker smoke tests. A complete Compose rollout against a real server remains a deployment-host check.

## Security and recovery

See docs/security-recovery.md for runtime controls, the restricted synthetic demo, database backup and restore procedures. Demo setup uses `python3 scripts/install.py --demo --start` on a dedicated installation.
