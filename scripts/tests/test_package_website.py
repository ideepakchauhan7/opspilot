import hashlib
import json
from pathlib import Path
import tempfile
import unittest
import zipfile

from scripts.package_website import ROOT, package


class PublicWebsitePackageTest(unittest.TestCase):
    def test_upload_contains_only_static_site_and_frontend_configuration(self):
        with tempfile.TemporaryDirectory() as temporary:
            output = Path(temporary) / 'upload'
            package(ROOT, output)
            config = json.loads((output / 'amplify.jsonc').read_text())
            self.assertEqual(config, {'name': 'opspilot-product',
                                      'deploy': {'output_directory': 'public'}})
            archive = output / 'opspilot-website.zip'
            digest, name = (output / 'SHA256SUMS').read_text().strip().split('  ')
            self.assertEqual(name, archive.name)
            self.assertEqual(digest, hashlib.sha256(archive.read_bytes()).hexdigest())
            with zipfile.ZipFile(archive) as zipped:
                expected = {'amplify.jsonc'} | {
                    path.relative_to(output).as_posix()
                    for path in (output / 'public').rglob('*') if path.is_file()}
                self.assertEqual(set(zipped.namelist()), expected)
                self.assertIn('public/index.html', expected)
                self.assertIn('public/public-deployment.html', expected)
                self.assertFalse(any(part.startswith('.') for name in expected
                                     for part in Path(name).parts))
                for name in expected:
                    self.assertEqual(zipped.read(name), (output / name).read_bytes())
            with self.assertRaises(FileExistsError):
                package(ROOT, output)
