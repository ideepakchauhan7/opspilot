"""Prepare a static-only AWS Amplify upload from reviewed website inputs."""
import argparse
import hashlib
from pathlib import Path
import shutil
import tempfile
import zipfile

if __package__:
    from .build_website import ROOT, build
else:
    from build_website import ROOT, build


def package(root, output, release=None):
    if output.exists():
        raise FileExistsError('Website package already exists. Choose a fresh --output directory.')
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix='.amplify-', dir=output.parent) as temporary:
        stage = Path(temporary)
        build(root, stage / 'public', release)
        shutil.copyfile(root / 'website/amplify.jsonc', stage / 'amplify.jsonc')
        # Enumerate the generated tree, never the checkout or installation directories.
        paths = [stage / 'amplify.jsonc', *sorted((stage / 'public').rglob('*'))]
        archive = stage / 'opspilot-website.zip'
        with zipfile.ZipFile(archive, 'w', zipfile.ZIP_DEFLATED) as zipped:
            for path in paths:
                if path.is_file():
                    zipped.write(path, path.relative_to(stage))
        digest = hashlib.sha256(archive.read_bytes()).hexdigest()
        (stage / 'SHA256SUMS').write_text(digest + '  ' + archive.name + '\n')
        output.mkdir()
        for path in stage.iterdir():
            path.replace(output / path.name)
    return output


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--release', type=Path)
    args = parser.parse_args()
    print(package(ROOT, args.output, args.release))


if __name__ == '__main__':
    main()
