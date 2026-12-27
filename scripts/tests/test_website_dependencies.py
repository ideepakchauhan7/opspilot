import io
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

from scripts.prepare_website_dependencies import prepare


class WebsiteDependencyTest(unittest.TestCase):
    def test_corrupt_download_is_rejected_before_writing_dependencies(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / 'website').mkdir()
            (root / 'website/requirements.txt').write_text('Markdown==3.10.2\n')
            with patch('urllib.request.urlopen', return_value=io.BytesIO(b'corrupt wheel')):
                with self.assertRaisesRegex(ValueError, 'checksum mismatch'):
                    prepare(root)
            self.assertFalse((root / 'website/.build-deps').exists())

    def test_requirement_change_requires_updating_the_wheel_pin(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / 'website').mkdir()
            (root / 'website/requirements.txt').write_text('Markdown==0.0.0\n')
            with patch('urllib.request.urlopen') as download:
                with self.assertRaisesRegex(ValueError, 'pinned wheel'):
                    prepare(root)
                download.assert_not_called()
