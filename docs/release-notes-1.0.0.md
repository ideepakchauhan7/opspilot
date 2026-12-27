# OpsPilot 1.0.0 release notes

## Distribution

OpsPilot is Apache 2.0 open source and self-hosted. Version 1.0.0 distributes reviewed application source, a guided Docker Compose installer, documentation, release checksums and local benchmark evidence. Docker images are built from source during installation. The product website is hosted separately on AWS Amplify. A hosted application demo is deferred.

## Included behavior

The release includes project-scoped service registration and dependencies, incident acknowledgment/resolution and evidence-based investigation, database-backed monitoring policies, approved public health endpoints with SSRF protection, configurable thresholds and concurrent workers, OAuth2 client-credentials push grants and deduplication, role-based dashboard flows and encrypted optional AI provider settings. Rules-based investigation requires no model account. Installation generates private credentials and requires a first-login password change.

The release candidate adds reproducible local performance measurement and release gates for matching benchmark evidence. A real PostgreSQL test verifies concurrent claim uniqueness and stale-lease fencing. Existing runtime code is reused. No artificial delays, benchmark-only authorization bypasses or relaxed SSRF rules are added to the application.

Unused Vite starter assets and obsolete frontend helpers have been removed. The product site uses a Node-only Amplify build; the Python packaging path remains available for source bundles with embedded downloads.

## Upgrade

Back up the application and identity databases, private installation environment and AI encryption key before upgrading. Keep the same Compose project name, volumes, credentials and origins. Extract the new bundle separately, verify its checksums and use the existing installation's environment/configuration with the documented Compose files. Do not run the fresh-install wizard over an existing realm or regenerate passwords for existing databases.

No migrations are rewritten for 1.0.0. The candidate upgrade check starts the published v0.1.0-preview.3 backend, creates synthetic records and grants, then starts the new backend against the same database and verifies those records and access. Your installation still needs its own backup and upgrade rehearsal. See INSTALLATION.md and docs/security-recovery.md.

## Verification boundaries

The benchmark is short, synthetic and local on a shared machine. See docs/performance.md and benchmarks/local-reference.json for workload, hardware, raw measurements, resource samples and exclusions. Those measurements establish no production SLA or minimum hardware specification.

Public application TLS, multi-host capacity, long-running overload/soak, alternate CPU architectures, remote/local model inference performance and a real production identity restore are outside the reference benchmark. Existing recovery tests restore both databases, but their identity fixture is not a complete live production realm restore. Third-party model services may have separate costs and are optional. AWS billing configuration has not been inspected.

Publishing is contingent on the tagged commit passing the release workflow. A version in source files or a local bundle does not establish that a public GitHub release exists. Use the published GitHub release assets after that workflow succeeds.
