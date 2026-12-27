# Docker release bundles

The source distribution contains everything used by the installation Compose files. Download either archive, verify its checksum, extract it and follow INSTALLATION.md. Python 3, Docker Engine and the Compose plugin are required. Image builds and image pulls need internet access and available disk space on the host.

## Build a bundle

From the checkout root, run the following command with the intended release version.

```sh
python3 scripts/build_release.py --version 0.1.0-preview.1
```

The command creates `releases/opspilot-0.1.0-preview.1/` containing a tar.gz archive, a ZIP archive and SHA256SUMS. Existing release directories are protected against replacement. All filenames inside an archive share one versioned root directory.

The packager reads a fixed list of installation files and selected application source trees. It excludes local environment files, generated realm imports, database volumes, Git history, dependency directories and compiled output. The release manifest records every payload file's SHA-256 digest, the source commit and whether the working tree contained modifications. Review and test the intended checkout before publishing. A bundle from a modified checkout is identified in release.json.

Archive ordering, permissions and timestamps are normalized. Identical payloads and release metadata produce identical archive bytes on the same Python toolchain. Docker base images and dependency repositories are resolved when building the images, so later image builds can change independently of archive checksums.

## Install from an archive

Verify the downloaded archives against SHA256SUMS, then extract one of them. On Linux, the checksum command is `sha256sum -c SHA256SUMS`. Obtain the checksum file from the trusted release channel along with the download. Checksums detect changes to downloaded bytes. Release signing and automated publication belong to the later release automation step.

In the extracted version directory, verify the payload and run guided setup.

```sh
python3 scripts/verify_release.py
python3 scripts/install.py --start
```

The installer builds the Java, React/Caddy and Python images from the included source. It pulls PostgreSQL and Keycloak using the installation Compose file. Use `--server` for separate HTTPS application and authentication domains. Read INSTALLATION.md for first login, credentials, roles, monitoring and AI configuration.

Archive verification checks the distributed payload. Installation subsequently adds private environment and generated configuration files. Keep those on the installation host and back up credentials separately.

## Existing installations

Retain the existing private environment file, generated configuration, encryption key and Compose project name when adopting a later bundle. The versioned extraction directory changes Compose's default project name. Pass the original project name explicitly with `docker compose -p ORIGINAL_PROJECT ...` so the updated containers reuse the intended volumes. Check that INSTALL_CONFIG_DIR and all bind-mount paths resolve to the existing configuration. Back up the databases before applying migrations, then rebuild with the original installation arguments and the new sources. Use fresh guided setup for a new installation.

The project source is licensed under Apache License 2.0, included as LICENSE. Container images and dependencies retain their respective licenses.

## Verification boundaries

The bundle tests extract the archives, verify checksums and file exclusions, run the extracted installer and validate both local and server Compose configurations without starting containers. The dashboard, Java backend and Keycloak login have separate local tests. A full installation from the downloaded archive, public TLS provisioning, multiple CPU architectures and offline image distribution require their own runtime verification before making those claims.
