# OpsPilot

OpsPilot is an open-source, self-hosted workspace for monitoring services and managing incidents.

It helps teams:

- Register services and dependencies
- Monitor service health
- Review incident impact
- Investigate incidents with rules or a local AI model
- Manage access at the workspace and project level

Website: https://opspilot-578jpe.amplify.app/

## Quick start

Requirements:

- Python 3
- Docker Engine
- Docker Compose plugin

Download a release from [GitHub Releases](https://github.com/ideepakchauhan7/opspilot/releases), verify and extract it, then run:

```sh
python3 scripts/verify_release.py
python3 scripts/install.py --start
```

On a local machine, OpsPilot is available at:

- Application: http://localhost:8088
- Authentication: http://localhost:8080

The installer asks for the first administrator email and creates a private environment file containing the generated passwords.

Sign in as `opspilot-admin`, use `FIRST_ADMIN_PASSWORD` from the private environment file, and change the password when prompted.

To keep credentials and generated configuration, back up the private `.env.install.*` file and `infrastructure/generated/` directory.

## Run from source

From a source checkout:

```sh
python3 scripts/install.py --start
```

Omit `--start` to prepare the configuration without starting containers:

```sh
python3 scripts/install.py
```

Use `python3 scripts/install.py --help` for available options.

## Monitoring

OpsPilot supports:

- Pull monitoring for approved public HTTP/HTTPS health endpoints
- Push monitoring for private services using authenticated integration clients
- Configurable failure and recovery thresholds
- Service dependency and incident impact views

To enable scheduled pull monitoring on an existing installation, include `compose.monitoring.yml` with the same environment file and Compose project options used during setup.

## AI investigations

OpsPilot can investigate incidents using built-in rules without an external account.

Project administrators may also enable:

- Operator-approved local Ollama models
- Explicitly enabled OpenAI integration

Remote AI providers may charge for usage. Store the AI encryption key securely; it is required to preserve encrypted provider credentials.

Investigation output includes hypotheses, citations, and suggested next steps. It is not proof of the root cause.

## Development

Backend:

```sh
mvn -B -ntp -f backend/pom.xml clean verify
```

Frontend:

```sh
npm --prefix frontend ci
npm --prefix frontend run lint
npm --prefix frontend run build
```

AI service:

```sh
python -m pip install -r ai-service/requirements-dev.txt -c ai-service/requirements.lock.txt
cd ai-service
python -m pytest
```

Installer tests:

```sh
python3 -m unittest discover -s scripts/tests
```

CI also runs Docker image, browser, identity, push, installer, and recovery checks.

## Backup and recovery

Before upgrading or changing infrastructure, back up:

- The application database
- The Keycloak database
- The private `.env.install.*` file
- `infrastructure/generated/`
- The AI encryption key

Recovery commands:

```sh
python3 scripts/recovery.py --help
```

Keep existing credentials, volumes, origins, and Compose project settings when rebuilding an installation. Restore into empty, isolated databases and verify sign-in and operational data before returning production traffic.

## Evaluation data

OpsPilot includes local synthetic benchmarks and evaluation datasets for monitoring, dependency impact, and incident diagnosis:

- [Monitoring and impact results](evaluations/monitoring-impact-reference.json)
- [Controlled fault cases](evaluations/controlled-cases.json)
- [Controlled local model results](evaluations/controlled-local-reference.json)
- [API benchmark](benchmarks/local-reference.json)

These are local experiments, not production capacity or accuracy guarantees.

## License

OpsPilot is licensed under the [Apache License 2.0](LICENSE).
