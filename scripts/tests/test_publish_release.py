import json
import base64
import os
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch

from scripts.publish_release import publish, version_from_tag, check, check


class PublishReleaseTest(unittest.TestCase):
    def test_validates_tag_before_using_it_as_a_version(self):
        self.assertEqual(version_from_tag('v0.1.0-preview.1'), '0.1.0-preview.1')
        for tag in ['main', 'v1', 'v../escape', 'v1.2.3;command', 'v1.2.3\nextra']:
            with self.assertRaises(ValueError):
                version_from_tag(tag)

    def test_only_clean_tagged_commits_on_main_are_eligible(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            def git(*args):
                subprocess.run(['git', *args], cwd=root, check=True,
                               stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            git('init', '--initial-branch=main')
            (root / 'source').write_text('fixture')
            git('add', 'source')
            git('-c', 'user.name=Fixture', '-c', 'user.email=fixture@example.org', 'commit', '-m', 'fixture')
            git('update-ref', 'refs/remotes/origin/main', 'HEAD')
            git('tag', 'v0.1.0')
            with patch('scripts.publish_release.ROOT', root), patch.dict(os.environ,
                    {'GITHUB_REF_TYPE':'tag', 'GITHUB_REF_NAME':'v0.1.0'}):
                self.assertEqual(check(), 'v0.1.0')
                (root / 'source').write_text('changed')
                with self.assertRaisesRegex(ValueError, 'clean checkout'):
                    check()
                git('checkout', '--', 'source')
                git('checkout', '--orphan', 'unrelated')
                git('-c', 'user.name=Fixture', '-c', 'user.email=fixture@example.org', 'commit', '-m', 'unrelated')
                git('tag', 'v0.2.0')
                with patch.dict(os.environ, {'GITHUB_REF_NAME':'v0.2.0'}):
                    with self.assertRaises(subprocess.CalledProcessError):
                        check()

    def test_upload_failure_keeps_draft_and_retry_resumes_it(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            for name in ['SHA256SUMS', 'opspilot-0.1.0.zip', 'opspilot-0.1.0.tar.gz']:
                (root / name).write_text('fixture')
            draft = {'tag_name':'v0.1.0', 'draft':True, 'assets':[]}
            with patch('scripts.publish_release.run') as run:
                run.return_value.stdout = base64.b64encode(json.dumps(draft).encode()).decode()
                publish('v0.1.0', root, 'owner/opspilot')
                commands = [call.args for call in run.call_args_list]
                self.assertEqual(commands[1][:3], ('gh','release','upload'))
                self.assertIn('--clobber',commands[1])
                self.assertEqual(commands[2][:3], ('gh','release','edit'))
                self.assertIn('--prerelease=false',commands[2])
            with patch('scripts.publish_release.run') as run:
                run.side_effect = [subprocess.CompletedProcess([], 0, stdout=base64.b64encode(json.dumps(draft).encode()).decode()),
                                   subprocess.CalledProcessError(1, ['gh','release','upload'])]
                with self.assertRaises(subprocess.CalledProcessError):
                    publish('v0.1.0', root, 'owner/opspilot')
                self.assertEqual(run.call_count,2)
            draft['draft'] = False
            with patch('scripts.publish_release.run') as run:
                run.return_value.stdout = base64.b64encode(json.dumps(draft).encode()).decode()
                with self.assertRaisesRegex(ValueError,'cannot be overwritten'):
                    publish('v0.1.0',root,'owner/opspilot')
                self.assertEqual(run.call_count,1)
            with patch('scripts.publish_release.run') as run:
                run.return_value.stdout = ''
                publish('v0.1.0',root,'owner/opspilot')
                commands = [call.args for call in run.call_args_list]
                self.assertEqual(commands[1][:3],('gh','release','create'))
                self.assertIn('--draft',commands[1])
                self.assertIn('--verify-tag',commands[1])
