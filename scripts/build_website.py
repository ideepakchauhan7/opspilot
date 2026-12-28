"""Build the static public website using explicit documentation and release inputs."""
import argparse
import hashlib
import json
from html import escape
from pathlib import Path
import re
import shutil
import tempfile

import markdown

ROOT = Path(__file__).resolve().parents[1]
GUIDES = json.loads((ROOT / 'website/guides.json').read_text())


def page(title, description, content, active='', home=False):
    if home:
        return f'''<!doctype html><html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>OpsPilot</title>
<meta name="description" content="Monitor service health, track incidents, and investigate problems on your own infrastructure.">
<link rel="icon" type="image/svg+xml" href="logo.svg"><link rel="stylesheet" href="styles.css"><meta name="theme-color" content="#118d4f"></head>
<body class="home"><a class="skip" href="#main">Skip to content</a>{content}</body></html>'''
    def link(name, label):
        current = ' aria-current="page"' if name == active else ''
        return f'<a href="{name}.html"{current}>{label}</a>'
    nav = link('installation', 'Docs') + link('downloads', 'Download')
    return f'''<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>OpsPilot</title><meta name="description" content="{escape(description, quote=True)}">
<link rel="icon" type="image/svg+xml" href="logo.svg"><link rel="stylesheet" href="styles.css"><meta name="theme-color" content="#ffffff"></head>
<body{' class="home"' if home else ''}><a class="skip" href="#main">Skip to content</a>
<header class="top"><a class="brand" href="index.html"><img class="brand-logo" src="logo.png" alt="" width="29" height="29"> OpsPilot</a>
<nav aria-label="Main">{nav}<a href="https://github.com/ideepakchauhan7/opspilot">GitHub ↗</a></nav></header>
{content}
<footer><a class="brand" href="index.html"><img class="brand-logo" src="logo.png" alt="" width="29" height="29">OpsPilot</a><p>Self-hosted operations. Apache 2.0.</p>
<a href="license.txt">License</a><a href="installation.html#architecture">Architecture</a><a href="installation.html#upgrades-and-recovery">Get help</a></footer>
</body></html>'''


def documentation(key, title, source):
    document = markdown.Markdown(extensions=['fenced_code', 'tables', 'toc'])
    rendered = document.convert(source)
    links = ''.join(f'<a href="{slug}.html"' + (' aria-current="page"' if slug == key else '')
                    + f'>{escape(label)}</a>' for slug, (label, _) in GUIDES.items())
    return page(title, 'OpsPilot guide to ' + title.lower(), f'''
<div class="docs"><aside><p class="eyebrow">Documentation</p><nav aria-label="Guides">{links}</nav>
<a class="text-link" href="sources/README.md" download>Download this guide ↓</a></aside>
<main id="main" class="prose">{rendered}</main><aside class="toc"><p class="eyebrow">On this page</p>{document.toc}</aside></div>''', 'installation')


def release_files(directory):
    checksums = directory / 'SHA256SUMS'
    if checksums.is_symlink():
        raise ValueError('Release checksums must be regular files')
    result = {}
    version = None
    for line in checksums.read_text().splitlines():
        digest, name = line.split('  ', 1)
        match = re.fullmatch(r'opspilot-([0-9]+\.[0-9]+\.[0-9]+(?:-[a-zA-Z0-9]+(?:[.-][a-zA-Z0-9]+)*)?)\.(tar\.gz|zip)', name)
        if not match or not re.fullmatch('[a-f0-9]{64}', digest) or name in result:
            raise ValueError('Invalid release checksum entry')
        if version and version != match[1]:
            raise ValueError('Mixed release versions')
        version = match[1]
        path = directory / name
        if path.is_symlink() or hashlib.sha256(path.read_bytes()).hexdigest() != digest:
            raise ValueError('Release checksum mismatch: ' + name)
        result[name] = path
    if not version or set(result) != {f'opspilot-{version}.tar.gz', f'opspilot-{version}.zip'}:
        raise ValueError('Both release archives are required')
    return version, result


def build(root, output, release=None):
    if output.exists():
        raise FileExistsError('Website output already exists. Choose a fresh --output directory.')
    version, archives = release_files(release) if release else (None, {})
    # Read all inputs before creating output. Only reviewed sources enter the public tree.
    guides = {key: (title, (root / source).read_text()) for key, (title, source) in GUIDES.items()}
    landing = (root / 'website/index.html').read_text()
    css = (root / 'website/styles.css').read_text()
    logo = (root / 'website/logo.svg').read_text()
    logo_png = (root / 'website/logo.png').read_bytes()
    license_text = (root / 'LICENSE').read_text()
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix='.website-', dir=output.parent) as staging:
        stage = Path(staging)
        (stage / 'sources').mkdir()
        (stage / 'index.html').write_text(page('Incident response, on your infrastructure',
            'Self-hosted service monitoring, incident management and evidence-based AI investigation.', landing, home=True))
        (stage / 'styles.css').write_text(css)
        (stage / 'logo.svg').write_text(logo)
        (stage / 'logo.png').write_bytes(logo_png)
        (stage / 'license.txt').write_text(license_text)
        for key, (title, source) in guides.items():
            (stage / f'{key}.html').write_text(documentation(key, title, source))
            (stage / 'sources' / 'README.md').write_text(source)
        if archives:
            (stage / 'downloads').mkdir()
            items = ''.join(f'<a class="button" href="downloads/{name}" download>{"ZIP" if name.endswith(".zip") else "tar.gz"} ↓</a>' for name in archives)
            for name, path in archives.items():
                shutil.copyfile(path, stage / 'downloads' / name)
            shutil.copyfile(release / 'SHA256SUMS', stage / 'downloads/SHA256SUMS')
            intro = f'<h1>Download OpsPilot</h1><p class="lead">Version {escape(version)} · Docker source distribution</p><div class="actions">{items}</div><p><a href="downloads/SHA256SUMS" download>SHA-256 checksums ↓</a></p>'
        else:
            intro = '<h1>Download OpsPilot</h1><p class="lead">Get a versioned Docker source bundle from GitHub Releases, or build from the open-source repository.</p>'
        body = intro + '''<div class="actions"><a class="button" href="https://github.com/ideepakchauhan7/opspilot/releases">Browse GitHub releases →</a><a class="text-link" href="https://github.com/ideepakchauhan7/opspilot">View source on GitHub ↗</a></div>
<p>Choose a published release and download its ZIP or tar.gz bundle and SHA256SUMS. If no release is published yet, clone the repository and build a bundle locally. GitHub's automatic source snapshots differ from the installer bundles attached by the release workflow.</p>
<h2>Install on your infrastructure</h2><p>Python 3, Docker Engine and Compose are required. Images are built from the included source. Image pulls and builds need internet access.</p>
<p>Verify the archive checksums, extract one archive and run the installer from its version directory.</p>
<pre><code>python3 scripts/verify_release.py
python3 scripts/install.py --start</code></pre>
<p><a href="installation.html">Follow the installation guide →</a></p><h2>Build a release locally</h2>
<pre><code>python3 scripts/build_release.py --version 1.0.0</code></pre>
<p><a href="installation.html#upgrades-and-recovery">Read the distribution and upgrade guide →</a></p>
<h2>Verification scope</h2><p>Local tests cover the application, roles, guided setup and archive extraction. Production server rollout, public TLS and performance benchmarks require separate verification. See the distribution guide for current validation boundaries.</p>'''
        (stage / 'downloads.html').write_text(page('Download', 'Download and install the OpsPilot Docker source distribution.', '<main id="main" class="prose standalone">' + body + '</main>', 'downloads'))
        # An exclusive destination prevents replacing a previous build or an arbitrary directory.
        output.mkdir()
        for path in stage.iterdir():
            path.replace(output / path.name)
    return output


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, default=ROOT / 'website/dist')
    parser.add_argument('--release', type=Path)
    args = parser.parse_args()
    print(build(ROOT, args.output, args.release))


if __name__ == '__main__':
    main()
