"""Verify an extracted OpsPilot release against its file manifest."""
import hashlib
import json
from pathlib import Path
import sys


def verify(root):
    manifest = json.loads((root / 'release.json').read_text())
    expected = dict(manifest['files'])
    sums = (root / 'SHA256SUMS').read_text().splitlines()
    checksums = dict(line.split('  ', 1)[::-1] for line in sums)
    if set(checksums) != set(expected) | {'release.json'}:
        raise ValueError('Checksum file and manifest disagree')
    for name, digest in checksums.items():
        relative = Path(name)
        if relative.is_absolute() or '..' in relative.parts:
            raise ValueError('Invalid release path')
        path = root / relative
        if any(part.is_symlink() for part in [path, *path.parents]):
            raise ValueError('Symlink in release')
        if hashlib.sha256(path.read_bytes()).hexdigest() != digest:
            raise ValueError('Checksum mismatch: ' + name)
        if name in expected and expected[name] != digest:
            raise ValueError('Manifest mismatch: ' + name)
    return manifest['version']


if __name__ == '__main__':
    try:
        print('Verified OpsPilot ' + verify(Path(__file__).resolve().parents[1]))
    except (ValueError, OSError, KeyError) as error:
        sys.exit(str(error))
