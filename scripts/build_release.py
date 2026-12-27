"""Package the current OpsPilot sources into self-contained Docker installation archives."""
import argparse
import gzip
import hashlib
import io
import json
from pathlib import Path
import re
import subprocess
import tarfile
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parents[1]
FILES = (
    'LICENSE', 'INSTALLATION.md', 'DISTRIBUTION.md', '.env.install.example',
    'docs/performance.md', 'docs/release-notes-1.0.0.md', 'benchmarks/local-reference.json',
    'docs/public-deployment.md', 'docs/ci-releases.md', 'docs/security-recovery.md', 'docs/monitoring.md', 'docs/ai.md', 'docs/architecture.md', 'docs/troubleshooting.md',
    'compose.install.yml', 'compose.install.local.yml', 'compose.install.server.yml',
    'compose.monitoring.yml', 'infrastructure/Caddyfile.install',
    'infrastructure/keycloak/opspilot-realm.json',
    'scripts/recovery.py', 'scripts/demo_data.py', 'scripts/install.py', 'scripts/prepare_install.py', 'scripts/smoke_install.py',
    'scripts/provision_integration.py', 'scripts/verify_release.py',
    'backend/Dockerfile', 'backend/pom.xml',
    'frontend/Dockerfile', 'frontend/.dockerignore', 'frontend/package.json',
    'frontend/package-lock.json', 'frontend/index.html', 'frontend/vite.config.js',
    'ai-service/Dockerfile', 'ai-service/requirements.txt', 'ai-service/requirements.lock.txt',
)
TREES = {'backend/src/main': {'.java', '.yml', '.yaml', '.sql', '.properties', '.xml'},
         'frontend/src': {'.js', '.jsx', '.css', '.svg', '.png'},
         'frontend/public': {'.json', '.svg', '.png', '.ico', '.txt'},
         'ai-service/app': {'.py'}}


def payload(root):
    paths = list(FILES)
    for directory, extensions in TREES.items():
        base = root / directory
        if not base.is_dir() or base.is_symlink():
            raise ValueError('Missing source directory: ' + directory)
        for path in base.rglob('*'):
            if path.is_symlink():
                raise ValueError('Symlink in source tree: ' + str(path.relative_to(root)))
            if path.is_file() and path.suffix in extensions:
                paths.append(path.relative_to(root).as_posix())
    result = {}
    for name in sorted(paths):
        path = root / name
        if any(parent.is_symlink() for parent in [path, *path.parents] if parent != root.parent):
            raise ValueError('Symlink in release input: ' + name)
        result[name] = path.read_bytes()
    return result


def build(root, version, output):
    if not re.fullmatch(r'[0-9]+\.[0-9]+\.[0-9]+(?:-[a-zA-Z0-9]+(?:[.-][a-zA-Z0-9]+)*)?', version):
        raise ValueError('Use a version such as 0.1.0-preview.1')
    output.mkdir(parents=True, exist_ok=True)
    destination = output / ('opspilot-' + version)
    if destination.exists():
        raise FileExistsError('Release directory already exists: ' + str(destination))
    files = payload(root)
    commit = subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=root, text=True).strip()
    dirty = bool(subprocess.check_output(['git', 'status', '--porcelain'], cwd=root))
    manifest = {'version': version, 'sourceCommit': commit, 'workingTreeModified': dirty,
                'distribution': 'docker-source',
                'files': {name: hashlib.sha256(data).hexdigest() for name, data in files.items()}}
    files['release.json'] = (json.dumps(manifest, indent=2, sort_keys=True) + '\n').encode()
    files['SHA256SUMS'] = ''.join(hashlib.sha256(data).hexdigest() + '  ' + name + '\n'
                                 for name, data in sorted(files.items())).encode()
    prefix = destination.name
    with tempfile.TemporaryDirectory(prefix='.release-', dir=output) as staging:
        staging = Path(staging)
        archive = staging / (prefix + '.tar.gz')
        with archive.open('wb') as stream:
            with gzip.GzipFile(filename='', mode='wb', fileobj=stream, mtime=0) as compressed:
                with tarfile.open(fileobj=compressed, mode='w', format=tarfile.USTAR_FORMAT) as tar:
                    for name, data in sorted(files.items()):
                        entry = tarfile.TarInfo(prefix + '/' + name)
                        entry.size, entry.mode, entry.mtime = len(data), 0o644, 0
                        tar.addfile(entry, io.BytesIO(data))
        with zipfile.ZipFile(staging / (prefix + '.zip'), 'w', zipfile.ZIP_DEFLATED) as archive:
            for name, data in sorted(files.items()):
                entry = zipfile.ZipInfo(prefix + '/' + name, (1980, 1, 1, 0, 0, 0))
                entry.external_attr = 0o100644 << 16
                entry.compress_type = zipfile.ZIP_DEFLATED
                archive.writestr(entry, data)
        checksums = ''.join(hashlib.sha256(path.read_bytes()).hexdigest() + '  ' + path.name + '\n'
                            for path in sorted(staging.iterdir()))
        (staging / 'SHA256SUMS').write_text(checksums)
        # Exclusive directory creation prevents concurrent builders replacing a release.
        destination.mkdir()
        for path in staging.iterdir():
            path.replace(destination / path.name)
    return destination


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--version', required=True)
    parser.add_argument('--output', type=Path, default=ROOT / 'releases')
    args = parser.parse_args()
    print(build(ROOT, args.version, args.output))


if __name__ == '__main__':
    main()
