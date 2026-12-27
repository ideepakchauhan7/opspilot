# Product website

The Git-connected Amplify deployment uses the Node-only builder. Run `npm ci --prefix website`, then `npm --prefix website run build` from a fresh checkout. Output is website/dist. Node.js 20 or newer is required. The root amplify.jsonc specifies this build, so Amplify does not depend on Python or pip. Run `npm --prefix website test` for local links, output exclusions and overwrite protection. GitHub CI also runs browser checks against this output.

The Python build below remains available for local packaging with embedded release archives. Both build paths read website/guides.json and the same landing page, CSS and documentation sources.

The site is generated from the product landing page and repository Markdown guides. It uses local CSS and no runtime JavaScript or external fonts. Python 3 and the pinned Markdown build dependency are required.

```sh
python3 -m venv website/.venv
website/.venv/bin/pip install -r website/requirements.txt
website/.venv/bin/python scripts/build_website.py
python3 -m http.server 8099 --bind 127.0.0.1 --directory website/dist
```

Open http://localhost:8099. To include a release download, pass its artifact directory explicitly.

```sh
website/.venv/bin/python scripts/build_website.py --release releases/opspilot-0.1.0-preview.1
```

The build checks archive SHA-256 digests before copying them. With no release argument, the download page explains how to build a bundle locally. Build into a fresh directory, or use the printed output from the prior build. Existing output directories are protected against replacement. Use --output to select a different destination.

Deploy the generated directory with any static web server. Configure the server to send the headers in website/Caddyfile if using Caddy. Those Caddy headers are not automatically applied by Amplify. The site and downloads use relative paths and work under a hosting subdirectory. Hosting metadata records observed provider results.

The input guides are INSTALLATION.md, DISTRIBUTION.md and the files named in scripts/build_website.py. Edit those canonical files to update web documentation. Downloaded Markdown and rendered HTML share the same build inputs. Site builds never scan the checkout for arbitrary assets or environment files.

Run python3 -m unittest scripts.tests.test_website for generated-link, archive and output checks. Browser checks can serve the generated directory with Playwright and an installed Chromium.

With Playwright available, run `node website/test_website.mjs` from the repository root after building the site. Set `CHROME_PATH` for an existing Chrome executable and `NODE_PATH` for an external Playwright installation. The test starts a temporary loopback server, checks desktop and mobile layouts, follows documentation and download links, and closes its browser and server.

## Public deployment

For Git-connected deployment, follow [GitHub and AWS Amplify](../docs/github-amplify.md). The repository-root amplify.jsonc builds website/dist from the complete repository. The website downloads page links to published GitHub Releases, so Amplify does not need to rebuild application bundles or store them itself. The website/amplify.jsonc file applies only to the optional manual upload package below.

The previous product website publication is https://opspilot.ideepakchauhan7.chatgpt.site through Sites hosting. website/deployment.json retains its verified version and deployment ID. The new target is AWS Amplify Basic with a static product website, documentation and downloads. The hosted application demo is deferred and is outside Step 37's revised scope.

Prepare the AWS upload using the existing builders from the developer checkout.

```sh
website/.venv/bin/python scripts/package_website.py --release releases/opspilot-0.1.0-preview.3 --output website/dist/amplify
```

The output has public/ for the website, amplify.jsonc with no backend configuration, opspilot-website.zip for console upload and SHA256SUMS. Deploy only this generated package. See [public deployment](../docs/public-deployment.md) for the Basic plan, console and CLI instructions, and post-deployment checks. Run python3 -m unittest scripts.tests.test_package_website to verify upload contents and output protection.
