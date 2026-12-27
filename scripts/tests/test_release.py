import hashlib
import os
from pathlib import Path
import subprocess
import tarfile
import tempfile
import unittest
import zipfile

from scripts.build_release import ROOT, build
from scripts.verify_release import verify


class ReleaseTest(unittest.TestCase):
    def test_archives_install_without_checkout_and_detect_changes(self):
        with tempfile.TemporaryDirectory() as folder:
            folder = Path(folder)
            release = build(ROOT, '0.1.0-test', folder / 'artifacts')
            checksums = (release / 'SHA256SUMS').read_text().splitlines()
            for line in checksums:
                digest, name = line.split('  ')
                self.assertEqual(digest, hashlib.sha256((release / name).read_bytes()).hexdigest())
            repeated = build(ROOT, '0.1.0-test', folder / 'repeat')
            for artifact in release.iterdir():
                self.assertEqual(artifact.read_bytes(), (repeated / artifact.name).read_bytes())
            archive = release / 'opspilot-0.1.0-test.tar.gz'
            with tarfile.open(archive) as tar:
                names = tar.getnames()
                tar.extractall(folder / 'extracted', filter='data')
            extracted = folder / 'extracted/opspilot-0.1.0-test'
            self.assertEqual(verify(extracted), '0.1.0-test')
            with zipfile.ZipFile(release / 'opspilot-0.1.0-test.zip') as zipped:
                self.assertEqual(set(names), set(zipped.namelist()))
                for name in names:
                    relative = name.split('/', 1)[1]
                    self.assertEqual(zipped.read(name), (extracted / relative).read_bytes())
            for name in names:
                parts = Path(name).parts
                self.assertFalse({'.git', 'node_modules', '.venv', 'target', 'generated'} & set(parts))
                self.assertFalse(any(part.startswith('.env') and part != '.env.install.example' for part in parts))
            # Exercise the real CLI from the extracted tree with no checkout imports.
            for server in (False, True):
                inputs = ('https://ops.example.org\nhttps://auth.example.org\n' if server else '')
                inputs += 'owner@example.org\n'
                child_env = {key: value for key, value in os.environ.items()
                             if key not in {'DB_PASSWORD','APP_ORIGIN','AUTH_ORIGIN','KEYCLOAK_DB_PASSWORD',
                                            'KEYCLOAK_ADMIN_PASSWORD','FIRST_ADMIN_EMAIL','FIRST_ADMIN_PASSWORD',
                                            'AI_INTERNAL_TOKEN','AI_ALLOW_OPENAI','AI_ENCRYPTION_KEY','INSTALL_CONFIG_DIR'}}
                subprocess.run(['python3', 'scripts/install.py'] + (['--server'] if server else []),
                               cwd=extracted, input=inputs, text=True, env=child_env,
                               check=True, stdout=subprocess.DEVNULL)
                mode = 'server' if server else 'local'
                subprocess.run(['docker', 'compose', '--env-file', '.env.install.' + mode,
                                '-f', 'compose.install.yml', '-f', 'compose.install.' + mode + '.yml',
                                'config', '--quiet'], cwd=extracted, env=child_env, check=True)
            (extracted / 'backend/pom.xml').write_text('tampered')
            with self.assertRaisesRegex(ValueError, 'Checksum mismatch'):
                verify(extracted)
            with self.assertRaises(FileExistsError):
                build(ROOT, '0.1.0-test', folder / 'artifacts')

    def test_invalid_versions_and_symlinks_are_rejected(self):
        with tempfile.TemporaryDirectory() as folder:
            folder = Path(folder)
            with self.assertRaises(ValueError):
                build(ROOT, '../escape', folder)
            from scripts.build_release import payload
            (folder / 'backend/src').mkdir(parents=True)
            (folder / 'backend/src/main').symlink_to(ROOT / 'backend/src/main')
            with self.assertRaisesRegex(ValueError, 'source directory'):
                payload(folder)
