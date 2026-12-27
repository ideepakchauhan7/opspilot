# Publish OpsPilot with GitHub and AWS Amplify

## What runs where

Use one public repository, https://github.com/ideepakchauhan7/opspilot, for the complete Apache 2.0 product source, tests, workflows and website. GitHub Actions validates the product and publishes installation archives through GitHub Releases. AWS Amplify Basic builds the static product website from that repository. Website visitors follow GitHub links to inspect source and download releases. They run the application on their own infrastructure.

A hosted application demo is deferred. Website publication requires no application server, database, Keycloak deployment or AI account. Source archives and checksums are public. Installation credentials and existing database records remain on the operator's machine.

## 1. Review what will become public

Run from /home/deepak/OpsPilot.

```sh
git branch --show-current
git remote -v
git status --short
git diff --stat
git diff --check
git ls-files -ci --exclude-standard
git add --dry-run .
```

The inspected branch is main and origin is already https://github.com/ideepakchauhan7/opspilot.git. Do not initialize another repository or replace this remote. The dry run previews candidates without staging them. This checkout contains earlier implementation changes as well as the website changes. Review the complete set, including deletions, before publishing it.

Commit product source, tests, Dockerfiles, Compose templates, migrations, documentation, LICENSE, scripts, the website and .github workflows. The root amplify.jsonc belongs in Git. Generated release archives belong in GitHub Releases instead of Git history.

Exclude real .env files, credentials, private keys, installation environments, generated realm files, database dumps, volumes, node_modules, target, virtual environments and generated website output. The repository's ignore rules cover common local outputs. Review configuration examples for placeholder values. Check untracked files too. The tracked-ignored-files command should print nothing. Ignore rules do not remove secrets from existing commits. Review Git history before exposing previously private content. If a real credential was committed, revoke it and address that history before publication. A text search alone cannot certify that a repository contains no secrets.

## 2. Validate, commit and push the product

Run the checks described in INSTALLATION.md and docs/ci-releases.md. A focused website check is:

```sh
python3 -m venv website/.venv
website/.venv/bin/pip install -r website/requirements.txt
website/.venv/bin/python -m unittest scripts.tests.test_website scripts.tests.test_package_website
```

After reviewing the inclusion set, stage and inspect it before committing.

```sh
git add .
git diff --cached --stat
git diff --cached --check
git diff --cached
```

Only continue once the staged diff contains the intended public source and no private installation state.

```sh
git commit -m "feat: publish self-hosted product, release automation and website"
git fetch origin
git log --oneline --left-right HEAD...origin/main
git push origin main
```

If the remote has commits missing locally or push is rejected, integrate those changes through the normal merge/review process and rerun affected checks. Do not force-push. Authenticate using GitHub's normal browser/credential-manager flow or gh auth login. Never embed a token in the remote URL or commit it.

On GitHub, confirm the repository is public and that LICENSE and the complete product directories are visible. Review README rendering and the Actions tab. The initial push activates the checked-in workflows. Wait for the CI run for the pushed commit to succeed. Local tests do not prove a GitHub-hosted run succeeded.

For routine updates, use a branch and pull request. Configure a ruleset for main requiring the actual successful quality check shown in Actions, and restrict version tag creation. Amplify's direct Git integration can deploy a main push before GitHub CI finishes, so protecting main is necessary to gate subsequent website changes on review and validation.

## 3. Publish downloadable installation bundles

Enable GitHub Actions and allow the pinned official actions in the repository settings. Permit the release workflow's publishing job to use contents write access. The workflow uses GitHub's job token. It needs no personal token or AWS secret.

Select an unused version tag on the intended, successfully validated main commit. This example uses v0.1.0-preview.3. Inspect existing tags and releases first, and choose a new version if it already exists.

```sh
git fetch origin --tags
git status --short
git log -1 --oneline
# Run only from the reviewed main commit after its CI succeeds.
git tag -a v0.1.0-preview.3 -m "OpsPilot 0.1.0 preview 3"
git push origin v0.1.0-preview.3
```

Watch the Release workflow. It checks main ancestry and version eligibility, runs the reusable validation suite, builds source bundles and publishes a draft only after uploads finish. A version with a suffix is marked as a prerelease.

Open https://github.com/ideepakchauhan7/opspilot/releases and verify these workflow-generated assets exist:

- opspilot-0.1.0-preview.3.tar.gz
- opspilot-0.1.0-preview.3.zip
- SHA256SUMS

Download the assets into a fresh directory and run sha256sum -c SHA256SUMS. Extract one archive and run python3 scripts/verify_release.py from its version directory. Then follow the installation guide. GitHub's automatic source ZIP/tar snapshots do not replace these installer bundles.

Do not overwrite a published release. Publish corrections using a new version. The website links to the releases listing rather than /releases/latest because preview releases may not appear as the latest stable release. No release is claimed available until its hosted workflow and assets are inspected.

## 4. Connect the same repository to Amplify

Open the new AWS Amplify console and choose the Basic plan, currently listed at $0/month. Its allowances are limited and resources pause when exhausted. Other AWS services can bill separately. Avoid paid upgrades and use the supplied HTTPS domain for this deployment. The older Amplify Hosting service has different free-tier terms. [AWS pricing](https://aws.amazon.com/amplify/pricing/)

Choose Deploy from GitHub. Authorize the AWS GitHub integration for only ideepakchauhan7/opspilot, select that repository and choose main as the production branch. Keep the root directory at ./ so the website builder can read the repository documentation. [AWS Git connection instructions](https://docs.aws.amazon.com/amplify/latest/userguide/deploy-your-app-app.html)

The repository-root amplify.jsonc supplies these settings:

| Setting | Value |
| --- | --- |
| App name | opspilot-product |
| Install | python3 scripts/prepare_website_dependencies.py |
| Build | PYTHONPATH=website/.build-deps python3 scripts/build_website.py |
| Output directory | website/dist |
| Backend | None |

Use a static site configuration. Do not select frontend/ as the root. That directory is the installed application's authenticated React dashboard. The product website is generated from website/ and the documentation by scripts/build_website.py. The configuration inside website/amplify.jsonc is for the separate manual upload package, not this Git-connected build. [Configuration reference](https://docs.aws.amazon.com/amplify/latest/userguide/yml-specification-syntax.html)

Review the settings, confirm there is no backend, and deploy. Python 3.10 or newer is required. The dependency preparation script uses Python's standard library to download the pinned pure-Python Markdown wheel from PyPI, checks its SHA-256 digest and extracts its importable package into website/.build-deps. It requires no pip, virtualenv, root access or system installation. The build command loads that directory with PYTHONPATH. The directory is ignored by Git and excluded from the published website. When changing requirements, update the wheel URL and hash together. Inspect the hosted logs for dependency preparation, site generation and publication. If the AWS console overrides the checked-in install or build commands, update those overrides to match this table and redeploy.

## 5. Limit automatic builds

Production should track main. Disable preview push, pull-request and fork-pull-request deployment events initially through the environment settings. This avoids building arbitrary branches and reduces use of the free allowance. Review trusted changes through GitHub CI.

If using an authenticated current AWS CLI with amplifygen3 support, the preview settings can also be changed with:

```sh
aws amplifygen3 env edit --app opspilot-product --env preview --deploy-on-push disable --deploy-on-pull-request disable --deploy-on-fork-pull-request disable
```

Select the same AWS region as the app. Check the resulting environment settings. A push to main then rebuilds the website from that commit. Creating a GitHub release alone does not trigger a new main commit, but the website's releases link automatically shows new published releases. [Continuous deployment settings](https://docs.aws.amazon.com/amplify/latest/userguide/continuous-deployment.html)

## 6. Verify and record the public result

Wait for AWS to report success. Use the URL it returns instead of guessing an amplify.app hostname. Verify homepage, documentation, GitHub navigation, releases link, desktop/mobile layout and missing-page 404 responses. From the website, download a release and verify its archive checksums. Confirm that there is no hosted-demo action.

Update website/deployment.json with the AWS URL, app/environment, deployment ID, source commit and observed verification result. Retain the previous Sites publication as history. Add the verified URL to README.md and the GitHub repository's About/Website setting. Commit those metadata updates through the normal review process. Update the existing Amplify app for future publications.

If the deployment is wrong, restore a previously verified deployment through Amplify or revert the website commit and redeploy. Keep versioned GitHub release assets intact. Step 37 is complete only after the hosted result is verified. Step 38 remains separate.

## Current evidence

The repository remote, branch, local workflow files and local website tests have been inspected. AWS access is unavailable in the current environment. This guide does not claim that the new source has been pushed, that a GitHub release has been published or that Amplify has deployed it.
