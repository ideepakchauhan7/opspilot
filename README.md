# OpsPilot

**Monitor services. Understand impact. Investigate incidents. Run it yourself.**

OpsPilot is an open-source, self-hosted workspace for monitoring services and managing incidents. Teams can track service health, see which dependencies may be affected, and investigate incidents using built-in rules or a supported local AI model. Run and adapt it in your own environment under the Apache 2.0 license.

[Product website](https://opspilot-578jpe.amplify.app/) · [Source](https://github.com/ideepakchauhan7/opspilot) · [Releases and downloads](https://github.com/ideepakchauhan7/opspilot/releases)

## Architecture

Java 21/Spring Boot stores services, dependencies, monitoring policies, incidents and project access in PostgreSQL. Keycloak authenticates users and integration clients. React provides the dashboard, Python/FastAPI supplies investigation assistance, and Caddy fronts the Docker Compose installation. The public product website is static and hosts no application demo.

## Installation

Install Python 3, Docker Engine and the Compose plugin. Download a workflow-generated ZIP or tar.gz bundle and SHA256SUMS from GitHub Releases. Verify the archive checksums, extract one bundle, then run from its version directory:

```sh
python3 scripts/verify_release.py
python3 scripts/install.py --start
```

From a source checkout, run the installer directly. Image builds and pulls require internet access. Local application and authentication origins are http://localhost:8088 and http://localhost:8080. Enter the first administrator's email when prompted. The installer generates a private .env.install.local file and realm/runtime configuration under infrastructure/generated/local. Sign in as opspilot-admin using FIRST_ADMIN_PASSWORD from that private environment file and complete the required password change. Keep credentials out of Git and chat.

For an HTTPS server, point separate application and authentication DNS names at the host, allow ports 80 and 443, and run:

```sh
python3 scripts/install.py --server --start
```

Omit --start to inspect configuration before launching. A failed build can be retried using the printed Compose command. Existing environment files stop fresh setup. Keep the same Compose project name and file arguments when restarting an installation. Public DNS, certificates, firewall rules and production-host operation require host-specific verification.

## Roles and team access

Create a workspace and project, register a service and select it to inspect dependencies, impact and monitoring settings. Realm roles and project membership both apply. Viewers read operational data, engineers manage incident workflows, and project administrators configure policies, integrations and AI settings. Workspace administrators manage projects, invitations and memberships. Backend checks enforce these boundaries independently of dashboard controls.

## Monitoring and integrations

Configure service-level intervals and failure/recovery thresholds. PULL policies require an approved public HTTP/HTTPS health endpoint. SSRF checks reject restricted addresses, literal IPs, credentials and redirects. Add compose.monitoring.yml to the existing installation command to enable scheduler egress, retaining the original environment, project name and local/server override.

Private services can send PUSH events using Keycloak client credentials and explicit per-service client/subject grants. Provision a sender through scripts/provision_integration.py, which prompts privately for an administrator token. Retries deduplicate by event ID and sender/service identity. Health recovery does not automatically resolve an incident; engineers retain that decision.

## AI configuration

Rules-based investigation works without a model account. Project administrators can select RULES, an operator-approved local OLLAMA model, or explicitly enabled OPENAI. For Ollama, configure AI_OLLAMA_URL and AI_OLLAMA_MODELS on the installation. Optional remote providers may incur charges. Preserve AI_ENCRYPTION_KEY for stored credentials.

Investigation responses contain hypotheses, citations, next steps and limitations. Citations and hypotheses do not confirm causality. Incident descriptions and resolution notes are excluded by default. Enabling free-text evidence changes what is sent to the configured provider.

## Upgrades and recovery

Back up both application and identity databases, private installation configuration and the encryption key before upgrading. Keep existing credentials, volumes, origins and Compose project name. Extract the new bundle separately, verify it, and use the existing environment/configuration to rebuild and restart. Do not rerun fresh setup over operational databases or regenerate their credentials.

Use python3 scripts/recovery.py --help for backup and restore commands. Coordinate writer shutdown for consistent backups, protect backup files, and restore into empty isolated databases first. The gateway blocks detailed management and identity-administration routes. Rehearse a real restore and verify sign-in, memberships, records and encrypted settings before switching production traffic.

## Verification boundaries

Version 1.0.0 is published as a Docker source distribution. Backend, AI, installer, identity, push, recovery, browser and Docker build checks passed for its release. The reference benchmark measured 215,914 requests with zero observed request errors and a worst per-case p95 of 12.41 ms on a shared local host. Raw results are in [benchmarks/local-reference.json](https://github.com/ideepakchauhan7/opspilot/blob/main/benchmarks/local-reference.json).

The reference uses 100 synthetic services, 1,000 seeded incidents, concurrency 1/4/8 and three five-second repeats per operation. It exercises real PostgreSQL and Keycloak. Upgrade preservation, concurrent retries, threshold transitions and scheduler observation persistence were checked. CPU/memory samples and content hashes are included. These short closed-loop tests establish no production SLA or maximum capacity. Public application TLS, long soak/overload, multi-host operation, other architectures, large dependency graphs and real production identity restores need separate qualification.

## Supplementary evaluations

Local supplementary data is stored under evaluations. The monitoring test observed 16 synthetic targets at 21.42 checks/s and 2.26 s p95 time from injected failure to a persisted incident across 40 trials. Settings were four workers, 500 ms between completed rounds, 50 ms endpoint delay, failure threshold three and recovery threshold two. Detection was observed through database polling every 25 ms. SQL/JDBC debug logging was active in that test runtime.

Graph evaluation mapped 250 edges across 100 services. Two simulated failures per root produced 200 cases, 1,900 true-positive impacted-service pairs and no false positives/negatives against an independent breadth-first oracle. The resulting 100% structural recall assumes hard dependencies and correct topology; it does not establish actual production outage recall.

The controlled diagnostic evaluation verified baseline success, failure under intervention and recovery after reversal for 50 episodes across five fault families. A local qwen2.5:1.5b model matched 20 first-hypothesis categories: 40% agreement under a frozen automatic rubric. Forty-two responses stayed in LLM mode and eight fell back to rules. Labels and restoration proof were withheld from requests. Captured errors were supplied as description evidence, equivalent to free-text enabled. These are repeated controlled fixtures, not independently labeled production incidents. The unranked hypothesis list and regex scoring do not establish independently human-graded top-1 RCA accuracy. The earlier handwritten 20-scenario evaluation scored 25% under a different rubric and is not directly comparable.

Datasets, source hashes, intervention proofs and every model response remain in evaluations. No runs or failures were discarded. Model sampling uses adapter defaults, so exact answers can vary. A downloaded temporary model cache is not part of the repository.

### Measured results

These are recorded local experiments, not production traffic or capacity guarantees. Values below are rounded for readability; the linked JSON reports retain the exact measurements and individual outcomes.

| Experiment                         | Recorded result                                                                                     | Conditions and scope                                                                                                                                          |
| ---------------------------------- | --------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Concurrent monitoring              | **16 synthetic services; 3,208 checks in 149.74 s; 21.42 checks/s**                           | Four workers, 50 ms endpoint delay, 500 ms between completed rounds; scheduled legacy targets, not database-policy/public-endpoint throughput                 |
| Incident detection                 | **2.26 s p95 across 40 injected failures**                                                    | Failure threshold 3, recovery threshold 2; time to persisted incident observed by 25 ms database polling                                                      |
| Dependency impact                  | **100 services, 250 dependency edges, 200 simulated failures; 100% structural impact recall** | 100 distinct roots tested twice; independent breadth-first oracle; 1,900 true-positive pairs, zero false positives or false negatives, 10 empty expected sets |
| Controlled AI diagnosis            | **20/50 category matches (40%); 42/50 LLM responses (84%); 8 fallbacks (16%)**                | Five local fault families repeated ten times; 20/42 agreement among LLM responses (47.62%); fallbacks count as incorrect in the overall score                 |
| Handwritten synthetic AI diagnosis | **5/20 category matches (25%); 14/20 LLM responses (70%); 6 fallbacks (30%)**                 | Earlier experiment with a different rubric; 5/14 agreement among LLM responses (35.71%); not a before/after comparison                                        |
| API reference workload             | **215,914 requests; zero observed errors; 12.41 ms worst per-case p95**                       | 100 seeded services, 1,000 incidents, four operations, concurrency 1/4/8, three five-second repeats each; 36 cases with real PostgreSQL and Keycloak          |

Evidence: [monitoring and impact report](https://github.com/ideepakchauhan7/opspilot/blob/main/evaluations/monitoring-impact-reference.json), [controlled fault dataset and restoration proofs](https://github.com/ideepakchauhan7/opspilot/blob/main/evaluations/controlled-cases.json), [controlled model report](https://github.com/ideepakchauhan7/opspilot/blob/main/evaluations/controlled-local-reference.json), [handwritten dataset](https://github.com/ideepakchauhan7/opspilot/blob/main/evaluations/rca-synthetic-cases.json), [handwritten model report](https://github.com/ideepakchauhan7/opspilot/blob/main/evaluations/rca-local-reference.json), and [API reference report](https://github.com/ideepakchauhan7/opspilot/blob/main/benchmarks/local-reference.json). These repository links become available when the corresponding files are pushed.

Both AI runs used **Qwen2.5:1.5b**, Q4_K_M quantization, through Ollama 0.33.3 and the Python/FastAPI investigation service. The recorded model digest begins `65ec06548149`. Each case received one response without retries or prompt tuning. The automatic rubric checks the first item in an unranked hypothesis list; multiple category matches and fallbacks count as incorrect. Diagnostic error text was enabled as description evidence. No independent human semantic grading or real production incident dataset was used.

### Controlled AI results by fault family

Every controlled episode passed a healthy baseline, failed during the intervention and succeeded after reversal. Ground-truth labels and restoration proof were withheld from the model.

| Injected fault                  | Episodes     | Category matches | Agreement     | Rule fallbacks |
| ------------------------------- | ------------ | ---------------- | ------------- | -------------- |
| DNS configuration failure       | 10           | 5                | 50%           | 1              |
| Untrusted TLS certificate       | 10           | 6                | 60%           | 2              |
| Upstream unavailable (HTTP 503) | 10           | 2                | 20%           | 1              |
| Faulty application revision     | 10           | 5                | 50%           | 3              |
| Worker pool exhaustion          | 10           | 2                | 20%           | 1              |
| **Total**                 | **50** | **20**     | **40%** | **8**    |

For completeness, the earlier handwritten synthetic run had the following outcomes under its separate rubric:

| Handwritten scenario family | Scenarios    | Category matches | Agreement     | Rule fallbacks |
| --------------------------- | ------------ | ---------------- | ------------- | -------------- |
| DNS failure                 | 4            | 4                | 100%          | 0              |
| TLS expiry                  | 4            | 1                | 25%           | 2              |
| Database pool exhaustion    | 4            | 0                | 0%            | 2              |
| Upstream outage             | 4            | 0                | 0%            | 1              |
| Deployment regression       | 4            | 0                | 0%            | 1              |
| **Total**             | **20** | **5**      | **25%** | **6**    |

Use the local/synthetic qualifiers when copying these bullets. The 40% score supports a controlled category-agreement claim, not a claim of top-1 root-cause accuracy on real incidents.

- Monitored **16 synthetic services at 21.42 checks/s**, with **2.26 s p95 incident detection across 40 injected failures**, using concurrent Spring Boot health checks in a local evaluation.
- Mapped **250 dependencies across 100 services**, achieving **100% structural impact recall across 200 simulated failures** against an independent graph oracle under a hard-dependency assumption.
- Evaluated evidence-grounded LLM investigations through a **Python/FastAPI service** using local **Qwen2.5:1.5b**; measured **40% first-hypothesis category agreement across 50 controlled fault episodes**, with **84% LLM response coverage**.
- Exercised authenticated APIs with **215,914 local benchmark requests**, observing **zero request errors** and a **12.41 ms worst per-case p95 latency** across 36 workload cases.

## Development and reproduction

Run these commands from a full source checkout; installation bundles contain only the files needed to run the product.

```sh
mvn -B -ntp -f backend/pom.xml clean verify
npm --prefix frontend ci
npm --prefix frontend run lint
npm --prefix frontend run build
python3 -m unittest discover -s scripts/tests
```

Install the AI-service development requirements with its requirements.lock.txt constraints, then run pytest from ai-service. Browser checks need Playwright and Chromium; set NODE_PATH and CHROME_PATH when using external installations. Run node tests/dashboard.mjs from frontend. Set TEST_KEYCLOAK=1, TEST_INSTALL_LOGIN=1 and TEST_RECOVERY=1 to enable the disposable Docker smoke tests.

The Linux reference benchmark requires the built JAR, Docker images postgres:17 and quay.io/keycloak/keycloak:26.8.3, Java 21 and the browser-test prerequisites:

```sh
python3 scripts/benchmark.py --jar backend/target/opspilot-api-1.0.0.jar --java /path/to/java21/bin/java --output /tmp/reference.json --seconds 5 --repeats 3 --concurrency 1 4 8
```

Add --upgrade-from-jar with a JAR built from the published preview tag to exercise upgrade preservation. The harness accepts no external application/database URL and cleans up its owned resources.

```sh
mvn -f backend/pom.xml -Dtest=MonitoringImpactBenchmarkTest -Dopspilot.evaluate=true -Dopspilot.evaluation.output=/tmp/monitoring-impact.json test
python3 scripts/collect_controlled_incidents.py --output /tmp/controlled-cases.json --repeats 10
```

With the recorded local model installed in an isolated Ollama server, run from ai-service:

```sh
.venv/bin/python evaluate_controlled.py --dataset /tmp/controlled-cases.json --ollama http://127.0.0.1:11435 --model qwen2.5:1.5b --output /tmp/controlled-results.json
```

Use fresh output paths. No paid API is required for these evaluations.

## Website and releases

The single documentation source is this README. The Amplify website uses Node.js 20 or newer and the root amplify.jsonc:

```sh
npm ci --prefix website --no-audit --no-fund
npm --prefix website run build
npm --prefix website test
```

Output is website/dist. Connect the repository root and main branch to Amplify, confirm the intended Basic plan and use the checked-in commands. No backend or secrets are needed for the website. AWS billing settings have not been inspected. GitHub Releases hosts the downloadable installation bundles.

The optional Python website builder uses website/requirements.txt and can embed checksum-verified release archives. scripts/package_website.py prepares a manual static upload using website/amplify.jsonc. Both paths refuse existing output directories and read only explicit inputs.

GitHub CI runs the checked-in quality workflow. After a clean main commit passes, push an unused version tag to trigger release validation and publication. The release workflow uploads tar.gz, ZIP and SHA256SUMS assets through a draft. Published assets are protected against replacement by the helper. Stable major-version releases require complete matching benchmark evidence. Restrict main and version-tag permissions through repository rulesets. Never force-push or overwrite published release assets to hide failures.
