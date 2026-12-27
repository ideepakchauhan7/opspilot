# CI and automated releases

## Validation workflow

.github/workflows/ci.yml runs on pull requests, pushes to main and manual dispatch. It calls validate.yml with read-only repository permissions. Release tags call the same reusable validation workflow before publication. Actions are pinned to official release commit hashes, and checkout credentials are not persisted.

The standard ubuntu-24.04 runner installs Temurin 21, Node 22, Python 3.12 and pinned Playwright tooling. Validation runs the Java integration tests and packages the executable backend JAR, tests the AI service, lints and builds React, and runs installer, browser, real Keycloak login, client-credentials delivery and recovery checks. Docker images used by disposable tests are pulled before tests that require them locally.

The workflow builds a candidate source bundle, generates the static product website, checks it in desktop/mobile Chromium and builds the backend, gateway and AI Docker images. Test reports and the candidate/site output are uploaded as short-lived workflow artifacts. Successful Docker builds establish buildability on the runner architecture. A complete public server rollout, restored real Keycloak operation and other CPU architectures need their own runtime verification.

Pull requests use the pull_request event and receive read-only workflow permissions. They use no deployment credentials or external model accounts. Concurrent validation runs on the same ref cancel older runs. Job timeouts bound execution. This configuration uses standard GitHub-hosted Ubuntu runners and public images. Review your repository's Actions eligibility and usage limits before enabling it in a private repository.

## Create a release

Commit and review the intended source, merge it into main, and inspect the successful CI run. Push a version tag on the intended main commit. For example, v0.1.0-preview.2 creates a prerelease. A tag such as v0.1.0 creates a normal release.

Release publication requires all of the following conditions.

- The tag matches the supported version format.
- The checked-out commit equals the version tag's commit.
- That commit is an ancestor of origin/main.
- The publication checkout is clean.
- The reusable validation workflow succeeds for that tag.

Only the publication job receives contents: write through GitHub's job token. It builds the tar.gz and ZIP distributions using the existing packager and uploads both archives and SHA256SUMS to a draft GitHub release. After every upload succeeds, it publishes the draft and sets prerelease status from the version suffix. The workflow has no production deployment step. Public deployment remains a separate roadmap step.

The release concurrency group serializes runs for a version tag. An interrupted upload leaves a draft that a rerun can resume. A draft with unexpected assets is rejected. A published release is protected against replacement by the helper. If publication succeeded but the run status was lost, inspect the release before retrying. The helper will report that an existing public release cannot be overwritten. Publish corrections under a new version tag.

Treat tag push permission as release permission. Configure repository rulesets for main and version tags through GitHub administration. Require the quality check for main, limit who can create release tags and review workflow changes. Those repository settings are outside the checked-in workflow configuration.

## Operator setup

Enable GitHub Actions for this repository and permit the pinned official actions. Ensure the repository permits the release job's contents write permission. Forks may require maintainer approval before their pull-request workflows can run. The pipeline uses GITHUB_TOKEN and requires no personal token or model-provider secret. Tests generate temporary credentials for their own containers.

No tag, remote branch or release is created by merely adding these files to a local checkout. A workflow becomes active when its files are committed and pushed to GitHub. Automated publication begins when an authorized version tag is pushed.

## Local checks

Run the existing validation commands from INSTALLATION.md and the browser instructions in website/README.md. The full Docker smoke suite can be enabled using the following command when the local images and Playwright browser are available.

```sh
TEST_KEYCLOAK=1 TEST_INSTALL_LOGIN=1 TEST_RECOVERY=1 python3 -m unittest discover -s scripts/tests
```

Run actionlint against .github/workflows/*.yml for workflow syntax and expression checks. Tests for scripts/publish_release.py use mocked GitHub calls to verify draft retry and published-release protection. They do not create a real release.

The GitHub-hosted run and publication must be checked after the workflow is pushed. Local success provides evidence for the commands that were run, while hosted runner provisioning, token permissions and actual asset publication remain unverified until that run occurs.

## Workflow reference

The shared validation job follows GitHub's reusable-workflow structure. See the [official reusable-workflow documentation](https://docs.github.com/en/actions/how-tos/reuse-automations/reuse-workflows).

## Stable release evidence

Stable tags at major version 1 or above also require benchmarks/local-reference.json. The eligibility check validates a complete repeated workload matrix, local latency/error budgets, deduplication and threshold correctness, preview-upgrade preservation, scheduler evidence and matching backend/harness content hashes. New measurements are required when those measured sources change. The evidence is synthetic local data with documented exclusions; the gate makes no production capacity claim. The reusable quality workflow also runs the actual PostgreSQL concurrent claim and stale-completion test before publication.
