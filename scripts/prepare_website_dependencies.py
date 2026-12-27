"""Fetch the pinned pure-Python website dependency without pip or system installs."""
import hashlib
import io
from pathlib import Path
import sys
import urllib.request
import zipfile

ROOT = Path(__file__).resolve().parents[1]
WHEEL_URL = 'https://files.pythonhosted.org/packages/de/1f/77fa3081e4f66ca3576c896ae5d31c3002ac6607f9747d2e3aa49227e464/markdown-3.10.2-py3-none-any.whl'
WHEEL_SHA256 = 'e91464b71ae3ee7afd3017d9f358ef0baf158fd9a298db92f1d4761133824c36'


def prepare(root=ROOT):
    if sys.version_info < (3, 10):
        raise RuntimeError('The website dependency requires Python 3.10 or newer')
    if (root / 'website/requirements.txt').read_text().strip() != 'Markdown==3.10.2':
        raise ValueError('Update the pinned wheel URL and digest when changing website requirements')
    with urllib.request.urlopen(WHEEL_URL, timeout=60) as response:
        wheel = response.read()
    if hashlib.sha256(wheel).hexdigest() != WHEEL_SHA256:
        raise ValueError('Website dependency checksum mismatch')
    destination = root / 'website/.build-deps'
    with zipfile.ZipFile(io.BytesIO(wheel)) as archive:
        # Metadata is required for Markdown's extension entry-point discovery.
        for name in archive.namelist():
            if name.startswith(('markdown/', 'markdown-3.10.2.dist-info/')) and not name.endswith('/'):
                relative = Path(name)
                if '..' in relative.parts or relative.is_absolute():
                    raise ValueError('Invalid wheel member')
                target = destination / relative
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_bytes(archive.read(name))
    return destination


if __name__ == '__main__':
    print(prepare())
