# Security, restricted demo and recovery

## Installation controls

The installation gateway exposes the dashboard, API, public authentication routes and basic health. Internal AI routes, Keycloak administration and detailed Actuator routes are blocked at the public gateway. Actuator exposes health, info, metrics and Prometheus only. API responses carry Cache-Control no-store. The gateway sets a content security policy, framing restrictions, MIME protection, referrer policy and camera/microphone/geolocation restrictions.

The installation Compose configuration sets no-new-privileges on runtime containers. The Java and Python application containers use their existing unprivileged users, drop all Linux capabilities, mount a read-only root filesystem and receive a bounded temporary filesystem at /tmp. Databases retain writable volumes and their entrypoint permissions. Keycloak and Caddy retain their necessary writable state. Container runtime policies supplement application authorization and host patching.

Keep the host, Docker images and dependencies updated through reviewed upgrades. This step adds controls and functional tests. A comprehensive security audit, dependency vulnerability assessment and production-host validation remain separate work.

## Restricted demo

Use a dedicated host or fresh checkout for a demo, and keep its database separate from operational data. The demo uses the same local ports as a normal installation. For loopback setup, run the following command.

```sh
python3 scripts/install.py --demo --start
```

The demo uses the fixed Compose project name opspilot-demo, a separate .env.install.demo-local environment file and infrastructure/generated/demo-local configuration. For a dedicated HTTPS host, add --server and provide separate demo application and authentication origins. The corresponding environment file ends in demo-server.

The account name remains opspilot-admin for installer compatibility, but the demo imports only the viewer realm role and binds a synthetic project membership. It requires a password change at first login. The backend's OPSPILOT_DEMO_ENABLED flag blocks API writes, machine event delivery, investigation requests, credential settings and grant settings even when a caller presents an admin token. Existing role and project checks still authorize reads. AI calls and polling are disabled in the generated environment.

After startup and migrations, --start imports synthetic services, an incident and health observations. Names and descriptions identify sample data. These values are illustrative and represent no benchmark or real outage. Share access only after setup completes. First sign-in updates Keycloak account state, and reading identity can initialize an application identity record. Demo restrictions apply to the application API.

If installation was generated without --start, run the printed Compose startup command, wait for backend health, then import the generated demo.sql into the demo database using psql with ON_ERROR_STOP=1. Retry only after inspecting the database. The seed uses one transaction and refuses duplicate IDs. A failed import rolls back its synthetic records. Remove and recreate a demo through your normal operator workflow when resetting it.

## Backup prerequisites

Back up the application database and Keycloak database together. Retain the original private installation environment, generated runtime configuration, encryption key, Compose project name, deployed version and image references separately. The recovery script backs up database contents. Caddy certificate state, host configuration and private installation files need their own protected copy.

Use container IDs from the intended installation, obtained with its existing docker compose arguments and ps -q SERVICE. postgres is the application database, identity-db is Keycloak's database, backend is the application writer and keycloak is the identity writer. Check the IDs before running recovery commands.

Backups contain sensitive identity and application records. Store them on protected encrypted storage with restricted access and a separate off-host copy. Choose retention according to your operational needs and rehearse recovery. The backup directory uses mode 0700 and dump files use 0600. Stored API credentials remain encrypted with the original application encryption key. Database dumps themselves contain other plaintext records and are not encrypted by this script.

## Take a backup

The following command accepts brief downtime. Replace every container placeholder and use a new backup directory.

```sh
python3 scripts/recovery.py backup \
  --directory /protected/backups/opspilot-before-upgrade \
  --application-db APP_DB_CONTAINER \
  --identity-db IDENTITY_DB_CONTAINER \
  --backend BACKEND_CONTAINER \
  --keycloak KEYCLOAK_CONTAINER \
  --stop-writers
```

The script checks that both writer containers are running with Docker auto-remove disabled, stops them, and creates PostgreSQL custom-format dumps. Stopping the backend and Keycloak prevents their normal writes while both snapshots are taken. Other direct database writers must also be quiesced by the operator. Writer containers restart on success or failure. A failed dump can leave a partial directory. A valid backup requires backup.json and both matching archives. Choose a fresh directory when retrying.

SHA-256 hashes detect damaged backup files. Trust the backup source and protect backup.json with the dumps. PostgreSQL custom archives must come from a trusted operator.

## Restore to fresh targets

Prepare two empty PostgreSQL databases using the original supported PostgreSQL version, preferably isolated from the running installation. Restore with no backend or Keycloak writers attached. Use the correct POSTGRES_USER and POSTGRES_DB settings in each container. The script uses the database container's own tools and credentials, so credentials stay out of host command arguments.

```sh
python3 scripts/recovery.py restore \
  --directory /protected/backups/opspilot-before-upgrade \
  --application-db EMPTY_APP_DB_CONTAINER \
  --identity-db EMPTY_IDENTITY_DB_CONTAINER
```

Before changing either target, the script checks both file hashes, validates the archive lists and refuses databases containing user relations. Each database restore uses a single transaction with exit-on-error, without restoring ownership or ACLs. The two databases have separate transactions. If the second restore fails, preserve the backup, discard the isolated restore targets through your operator workflow and retry into fresh empty targets. Resolve the reported cause before reconnecting writers.

Restore the original private environment and AI_ENCRYPTION_KEY. Start the matching backend and Keycloak versions against the restored databases in isolation. Check migrations, user sign-in, project access, service registry, incident history, machine grants and AI credential decryption. Verify health and access restrictions before switching traffic. A restored database should use the same public issuer and application origin unless an intentional identity migration is performed. Test backups before relying on them for an upgrade rollback.

## Local verification

Run the Java tests and the standard script tests. The recovery drill is explicitly opt-in because it starts disposable PostgreSQL containers.

```sh
mvn -f backend/pom.xml verify
python3 -m unittest discover -s scripts/tests
TEST_RECOVERY=1 python3 -m unittest scripts.tests.test_recovery
```

The recovery test applies the application's migrations, imports synthetic demo records, backs up and restores both databases and verifies membership, incident and encrypted credential bytes. The identity database uses a test table, and writer containers simulate processes for the stop/restart check. Starting a restored real Keycloak realm and a complete hardened Compose deployment needs a separate operational drill. Test values provide functional evidence and carry no performance claim.
