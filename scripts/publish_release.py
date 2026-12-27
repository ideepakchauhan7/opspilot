"""Validate a pushed version tag and publish complete assets through a GitHub draft release."""
import argparse
import base64
import json
import os
import re
import subprocess

if __package__:
    from .build_release import ROOT, build
    from .release_readiness import check_evidence
else:
    from build_release import ROOT, build
    from release_readiness import check_evidence


def run(*args, **kwargs):
    return subprocess.run(args, cwd=ROOT, check=True, **kwargs)


def version_from_tag(tag):
    if not re.fullmatch(r'v[0-9]+\.[0-9]+\.[0-9]+(?:-[a-zA-Z0-9]+(?:[.-][a-zA-Z0-9]+)*)?', tag):
        raise ValueError('Release tags must look like v0.1.0 or v0.1.0-preview.1')
    return tag[1:]


def check():
    if os.environ.get('GITHUB_REF_TYPE') != 'tag':
        raise ValueError('Publication requires a version tag')
    tag = os.environ.get('GITHUB_REF_NAME', '')
    version_from_tag(tag)
    head = run('git', 'rev-parse', 'HEAD', capture_output=True, text=True).stdout.strip()
    tagged = run('git', 'rev-parse', tag + '^{commit}', capture_output=True, text=True).stdout.strip()
    if head != tagged:
        raise ValueError('The checkout does not match the release tag')
    run('git', 'merge-base', '--is-ancestor', 'HEAD', 'origin/main')
    if run('git', 'status', '--porcelain', capture_output=True, text=True).stdout.strip():
        raise ValueError('Release publication requires a clean checkout')
    version = version_from_tag(tag)
    if '-' not in version and int(version.split('.')[0]) >= 1:
        check_evidence(ROOT)
    return tag


def publish(tag, directory, repository):
    if not re.fullmatch(r'[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+', repository):
        raise ValueError('Invalid repository name')
    # A failed API call must never be interpreted as a missing release.
    response = run('gh', 'api', '--paginate', f'repos/{repository}/releases',
                   '--jq', '.[] | @base64',
                   capture_output=True, text=True).stdout
    releases = [json.loads(base64.b64decode(line)) for line in response.splitlines() if line.strip()]
    existing = next((release for release in releases if release['tag_name'] == tag), None)
    assets = sorted(path for path in directory.iterdir() if path.is_file())
    expected = {'SHA256SUMS', f'opspilot-{version_from_tag(tag)}.zip',
                f'opspilot-{version_from_tag(tag)}.tar.gz'}
    if {path.name for path in assets} != expected:
        raise ValueError('Release directory must contain exactly the expected archives and checksums')
    if existing:
        if not existing['draft']:
            raise ValueError('Published releases cannot be overwritten')
        if {asset['name'] for asset in existing['assets']} - expected:
            raise ValueError('The draft contains unexpected assets')
        run('gh', 'release', 'upload', tag, *map(str, assets), '--clobber', '--repo', repository)
    else:
        run('gh', 'release', 'create', tag, *map(str, assets), '--draft', '--verify-tag',
            '--generate-notes', '--title', 'OpsPilot ' + version_from_tag(tag), '--repo', repository)
    # Assets stay private in a draft until every upload succeeds. Retry resumes that draft.
    run('gh', 'release', 'edit', tag, '--draft=false',
        '--prerelease=' + str('-' in version_from_tag(tag)).lower(), '--repo', repository)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('action', choices=['check', 'publish'])
    args = parser.parse_args()
    tag = check()
    if args.action == 'publish':
        directory = build(ROOT, version_from_tag(tag), ROOT / 'releases')
        publish(tag, directory, os.environ.get('GITHUB_REPOSITORY', ''))
    else:
        print('Eligible release tag ' + tag)


if __name__ == '__main__':
    main()
