# OpsPilot

OpsPilot is a self-hosted incident management and service monitoring product with evidence-based investigation assistance. The source is licensed under Apache 2.0.

The Java/Spring Boot backend stores services, health policies, incidents and project memberships in PostgreSQL. Keycloak handles authentication. The React dashboard supports viewer, engineer and administrator workflows. A Python/FastAPI service supplies local rules, operator-approved Ollama models and an optional OpenAI adapter.

Start with [guided installation](INSTALLATION.md). Read [Docker distribution](DISTRIBUTION.md) for release archives and upgrades. The additional guides cover [monitoring and integrations](docs/monitoring.md), [AI configuration](docs/ai.md), [architecture](docs/architecture.md) and [troubleshooting](docs/troubleshooting.md) and [security and recovery](docs/security-recovery.md). The [CI and release guide](docs/ci-releases.md) describes validation gates and version-tag publication.

## Run locally

With Docker Engine, Compose and Python 3 installed, run the following command from a fresh checkout or extracted source bundle.

```sh
python3 scripts/install.py --start
```

The installer asks for the first administrator's email, generates private credentials and prints the application origin. Keycloak requires a password change on first login. An existing installation must retain its environment, encryption key, volumes and Compose project name when upgrading.

## Public website

Follow the [complete GitHub and AWS Amplify guide](docs/github-amplify.md) to review and push the product source, publish downloadable GitHub releases, and deploy the website from the same repository. The website links to [the source repository](https://github.com/ideepakchauhan7/opspilot) and [GitHub Releases](https://github.com/ideepakchauhan7/opspilot/releases).

The existing public product website is https://opspilot.ideepakchauhan7.chatgpt.site. It serves documentation and Docker source downloads. Step 37 now targets a website-only deployment on AWS Amplify Basic. The hosted application demo is deferred. See the [public deployment guide](docs/public-deployment.md) for the prepared upload and AWS publication steps.

See [website build instructions](website/README.md). The website is static and can be served independently of the application. Generated documentation shares the installation and distribution guides above. The site builder can copy a locally verified release into its download directory.

## Status

The current distribution is a preview that builds Docker images from source. Local tests cover the application, role boundaries, installer, first Keycloak login and bundle extraction. The product website has an existing Sites publication. Amplify publication awaits AWS account access and verification. Production recovery drills, performance benchmarks and the v1.0 release remain future work. A production server rollout needs validation on its deployment host.
