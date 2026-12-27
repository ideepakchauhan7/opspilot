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

The public product website is https://opspilot-578jpe.amplify.app/. Its 12 pages, local links and anchors, missing-page handling, and GitHub repository/release destinations passed public HTTPS checks. The AWS billing plan and provider deployment details have not been inspected. The hosted application demo is deferred. See the [public deployment guide](docs/public-deployment.md) for the prepared upload and AWS publication steps.

See [website build instructions](website/README.md). The website is static and can be served independently of the application. Generated documentation shares the installation and distribution guides above. The site builder can copy a locally verified release into its download directory.

## Status

The distribution builds Docker images from source. Version 1.0.0 release notes are in [the release guide](docs/release-notes-1.0.0.md). Local tests cover the application, role boundaries, installer, first Keycloak login and bundle extraction. The product website is publicly accessible on AWS Amplify and passed HTTP checks. The prior Sites publication is retained in deployment history. [Local benchmark evidence](docs/performance.md) covers authenticated reads, push events, outage/recovery processing, concurrent scheduling and preview upgrades. It is synthetic shared-host evidence, not a production SLA. Production recovery drills remain operator work. A production server rollout needs validation on its deployment host.
