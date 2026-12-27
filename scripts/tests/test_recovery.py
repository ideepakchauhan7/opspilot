import os
from pathlib import Path
import secrets
import subprocess
import tempfile
import time
import unittest
from unittest.mock import patch

from scripts.recovery import backup, restore
from scripts.demo_data import seed
from scripts.build_release import ROOT


class RecoveryTest(unittest.TestCase):
    def test_corrupted_backups_fail_before_docker(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            (root / 'backup.json').write_text('{"format":1,"files":{"application.dump":"bad","identity.dump":"bad"}}')
            (root / 'application.dump').write_bytes(b'changed')
            with patch('scripts.recovery.docker') as docker:
                with self.assertRaisesRegex(ValueError, 'checksum mismatch'):
                    restore(root, 'empty-app', 'empty-identity')
                docker.assert_not_called()

    def test_dump_failure_restarts_both_writers(self):
        with tempfile.TemporaryDirectory() as folder:
            with patch('scripts.recovery.docker') as docker, patch('scripts.recovery.db') as db:
                docker.return_value.stdout = 'true false'
                db.side_effect = RuntimeError('simulated dump failure')
                with self.assertRaisesRegex(RuntimeError, 'dump failure'):
                    backup(Path(folder) / 'partial', 'db1', 'db2', ['app', 'auth'])
                commands = [call.args for call in docker.call_args_list]
                self.assertIn(('start', 'app'), commands)
                self.assertIn(('start', 'auth'), commands)
                self.assertFalse((Path(folder) / 'partial/backup.json').exists())

    @unittest.skipUnless(os.getenv('TEST_RECOVERY') == '1', 'Requires local PostgreSQL Docker image')
    def test_real_dump_restore_demo_and_nonempty_refusal(self):
        containers = []
        def run(*args, **kwargs):
            return subprocess.check_output(['docker', *args], **kwargs)
        def sql(target, statement):
            return run('exec', '-i', target, 'psql', '-U', 'postgres', '-v', 'ON_ERROR_STOP=1',
                       '-Atq', input=statement.encode()).decode().strip()
        try:
            for i in range(6):
                args = ['run', '-d', '--pull=never', '-e', 'POSTGRES_PASSWORD',
                        '-e', 'POSTGRES_DB=postgres', '-e', 'POSTGRES_USER=postgres', 'postgres:17']
                if i >= 4:
                    args += ['bash', '-c', "trap 'exit 0' TERM; while :; do sleep 1; done"]
                containers.append(run(*args, env={**os.environ, 'POSTGRES_PASSWORD':secrets.token_urlsafe(32)}).decode().strip())
            for target in containers[:4]:
                for _ in range(60):
                    ready = subprocess.run(['docker','exec',target,'pg_isready','-U','postgres'],
                                           stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
                    if ready.returncode == 0: break
                    time.sleep(.5)
                else: self.fail('PostgreSQL did not start')
            app, identity, new_app, new_identity, backend, keycloak = containers
            for migration in sorted((ROOT / 'backend/src/main/resources/db/migration').glob('V*.sql')):
                sql(app, migration.read_text())
            sql(app, seed('http://localhost:8080/realms/opspilot'))
            sql(app, "INSERT INTO project_ai_settings(project_id,provider,model,encrypted_key) "
                     "VALUES ('00000000-0000-4000-8000-000000000002','OPENAI','fixture',decode('1234','hex'))")
            sql(identity, "CREATE TABLE realm_fixture(id text primary key); INSERT INTO realm_fixture VALUES ('identity-preserved')")
            with tempfile.TemporaryDirectory() as folder:
                directory = Path(folder) / 'backup'
                backup(directory, app, identity, [backend, keycloak])
                self.assertEqual(directory.stat().st_mode & 0o777, 0o700)
                restore(directory, new_app, new_identity)
                self.assertEqual(sql(new_app, 'SELECT count(*) FROM incidents'), '1')
                self.assertEqual(sql(new_app, 'SELECT role FROM project_memberships'), 'VIEWER')
                self.assertEqual(sql(new_app, "SELECT encode(encrypted_key,'hex') FROM project_ai_settings"), '1234')
                self.assertEqual(sql(new_identity, 'SELECT id FROM realm_fixture'), 'identity-preserved')
                with self.assertRaisesRegex(ValueError, 'user objects'):
                    restore(directory, new_app, new_identity)
                self.assertEqual(sql(new_app, 'SELECT count(*) FROM incidents'), '1')
        finally:
            for target in containers:
                subprocess.run(['docker','rm','-f',target], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
