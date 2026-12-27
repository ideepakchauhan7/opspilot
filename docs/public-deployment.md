# Public website deployment

For the preferred GitHub-connected deployment, use docs/github-amplify.md. It covers pushing the complete open-source repository, publishing versioned GitHub assets and building the website from main using the root amplify.jsonc. The manual upload approach below remains an alternative.

## Step 37 scope

The public deployment contains the product website, documentation, Apache 2.0 license and downloadable Docker source bundles. Visitors install OpsPilot on their own infrastructure. The primary actions are self-hosting, downloading and reading the source.

A hosted application demo is deferred. Publishing the website does not start the React dashboard, Spring Boot backend, FastAPI service, Keycloak or PostgreSQL. The restricted demo installer remains available for an operator's own installation in the security and recovery guide.

## Free AWS Amplify plan

Use the new AWS Amplify Basic plan, listed at $0 per month. Its account-wide allowances currently include 5 vCPU-hours of hosting compute including builds, 400 GB-hours of hosting memory, 100 GB transfer and one million requests. Resources pause when allowances run out. Other AWS services can have separate charges. Check the account's selected plan before deploying. The older Amplify Hosting offering has different free-tier eligibility and usage pricing. [AWS Amplify pricing](https://aws.amazon.com/amplify/pricing/)

This site needs no managed backend, sign-in, paid custom domain or external AI service. Use the provider-issued HTTPS domain. Leave the Basic plan selected and do not enable paid upgrades or other services for this deployment.

## Prepare the upload

Run these commands from the developer checkout with Python 3, Docker Compose and the website build dependency installed. The release tests run the installer in an extracted temporary bundle and validate its Compose configuration. They do not start the full application.

```sh
python3 -m venv website/.venv
website/.venv/bin/pip install -r website/requirements.txt
website/.venv/bin/python -m unittest scripts.tests.test_website scripts.tests.test_package_website scripts.tests.test_release
python3 scripts/build_release.py --version 0.1.0-preview.3
website/.venv/bin/python scripts/package_website.py --release releases/opspilot-0.1.0-preview.3 --output website/dist/amplify
```

Builds refuse existing output paths. Use a new release version and a fresh output path for later updates. The package contains a public directory of HTML, CSS, documentation and checksum-verified downloads, a frontend-only amplify.jsonc configuration, an upload ZIP and its SHA-256 checksum. It uses the existing website and release builders. It does not scan installation environments or database volumes.

The downloaded source bundles include application source and a placeholder configuration example so visitors can install the product. They contain no running application or operator credentials.

## Publish through the AWS console

Sign in to the new AWS Amplify console with the intended AWS account. Confirm Basic is selected. Choose Upload code and upload website/dist/amplify/opspilot-website.zip. The ZIP has amplify.jsonc at its root and the website in public, matching deploy.output_directory. Keep the root directory at ./ and use the static output configuration. No dependency installation or build command is needed for this already generated site. Confirm that no backend is selected before creating and deploying the app. [Deploy without Git](https://docs.aws.amazon.com/amplify/latest/userguide/manual-deploys.html)

The site has separate HTML documentation pages. Keep real missing files as 404 responses instead of routing every request to index.html.

## Publish through the AWS CLI

Use an up-to-date official AWS CLI with amplifygen3 support. The locally inspected CLI was 2.34.14. Check support with aws amplifygen3 help before deployment. Sign in through aws login or the organization's SSO flow. Keep AWS credentials out of the checkout and chat.

From website/dist/amplify, after checking the Basic plan and selecting a supported AWS region, deploy the public directory as prebuilt output.

```sh
aws amplifygen3 deploy --env production --prebuilt public
```

The configuration names the app opspilot-product. With no existing app, deploy can create it and its IAM roles. Reuse the same app for updates. If that name already identifies another application, stop and choose a dedicated name in the configuration. [Amplify deploy command](https://docs.aws.amazon.com/cli/latest/reference/amplifygen3/deploy.html)

Only publish from the generated package directory. A normal source upload from the repository root can include unrelated working files. The configuration has no backend block. [Amplify configuration reference](https://docs.aws.amazon.com/amplify/latest/userguide/yml-specification-syntax.html)

## Verification and status

Wait for AWS to report successful deployment and take the actual HTTPS URL and deployment ID from AWS. Check the homepage and documentation on desktop and mobile. Follow the self-hosting and download links, download both archives and verify their checksums. Confirm there is no hosted-demo call to action and that a missing URL returns 404.

Record AWS's result and observed checks in website/deployment.json. Keep the existing Sites publication record as history. An upload package or a successful local browser test does not establish an Amplify deployment. Until account access and publication are verified, the Amplify migration remains pending. Step 38 has not started.
