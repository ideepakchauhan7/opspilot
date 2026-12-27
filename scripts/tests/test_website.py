from html.parser import HTMLParser
import hashlib
from pathlib import Path
import tempfile
import unittest
from urllib.parse import unquote, urlsplit

from scripts.build_website import ROOT, build


class Links(HTMLParser):
    def __init__(self):
        super().__init__()
        self.targets = []
        self.ids = set()

    def handle_starttag(self, tag, attrs):
        attributes = dict(attrs)
        if 'id' in attributes:
            self.ids.add(attributes['id'])
        for name in ('href', 'src'):
            if name in attributes:
                self.targets.append(attributes[name])


class WebsiteTest(unittest.TestCase):
    def test_links_anchors_sources_and_output_protection(self):
        with tempfile.TemporaryDirectory() as folder:
            output = build(ROOT, Path(folder) / 'site')
            for file in output.glob('*.html'):
                parsed = Links()
                parsed.feed(file.read_text())
                self.assertIn('main', parsed.ids)
                for target in parsed.targets:
                    url = urlsplit(target)
                    if url.scheme or url.netloc:
                        continue
                    destination = file.parent / unquote(url.path) if url.path else file
                    self.assertTrue(destination.is_file(), (file.name, target))
                    if url.fragment:
                        other = Links()
                        other.feed(destination.read_text())
                        self.assertIn(url.fragment, other.ids, (file.name, target))
            self.assertEqual((output / 'sources/installation.md').read_bytes(),
                             (ROOT / 'INSTALLATION.md').read_bytes())
            self.assertFalse((output / 'downloads').exists())
            self.assertFalse(list(output.rglob('.env*')))
            with self.assertRaises(FileExistsError):
                build(ROOT, output)

    def test_release_copies_only_verified_archives(self):
        with tempfile.TemporaryDirectory() as folder:
            folder = Path(folder)
            release = folder / 'release'
            release.mkdir()
            sums = []
            for suffix in ('zip', 'tar.gz'):
                name = 'opspilot-0.1.0-test.' + suffix
                (release / name).write_bytes(b'fixture for download copy')
                sums.append(hashlib.sha256((release / name).read_bytes()).hexdigest() + '  ' + name)
            (release / 'SHA256SUMS').write_text('\n'.join(sums) + '\n')
            (release / '.env').write_text('private test sentinel')
            output = build(ROOT, folder / 'site', release)
            self.assertEqual(len(list((output / 'downloads').iterdir())), 3)
            self.assertIn('0.1.0-test', (output / 'downloads.html').read_text())
            (release / 'opspilot-0.1.0-test.zip').write_bytes(b'changed')
            with self.assertRaisesRegex(ValueError, 'checksum mismatch'):
                build(ROOT, folder / 'bad', release)
            self.assertFalse((folder / 'bad').exists())
