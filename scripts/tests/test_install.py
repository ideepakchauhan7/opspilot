import os
from scripts import prepare_install
import base64
import json
from pathlib import Path
import tempfile
import unittest

from scripts.install import configure, ROOT


class FreshInstallTest(unittest.TestCase):
    def test_private_inputs_and_realm(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            for name in [".env.install.example", "compose.install.yml",
                         "infrastructure/keycloak/opspilot-realm.json"]:
                path = root / name
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_bytes((ROOT / name).read_bytes())
            args = root, "http://localhost:8088", "http://localhost:8080", "admin@example.org"
            from unittest.mock import patch
            with patch.dict(os.environ, {"DB_PASSWORD": "test-override"}):
                with self.assertRaisesRegex(ValueError, "exported installation variables"):
                    configure(*args)
            self.assertFalse((root / ".env.install.local").exists())
            env, mode = configure(*args)
            self.assertEqual(mode, "local")
            self.assertEqual(env.stat().st_mode & 0o777, 0o600)
            values = dict(line.split("=", 1) for line in env.read_text().splitlines())
            self.assertEqual(len(base64.b64decode(values["AI_ENCRYPTION_KEY"])), 32)
            folder = root / values["INSTALL_CONFIG_DIR"]
            public = (folder / "runtime-config.json").read_text()
            realm = (folder / "realm/opspilot-realm.json").read_text()
            admin, = json.loads(realm)["users"]
            self.assertTrue(admin["credentials"][0]["temporary"])
            self.assertEqual(admin["realmRoles"], ["opspilot-admin"])
            self.assertIn("${OPSPILOT_FIRST_PASSWORD}", realm)
            for key in ["AI_INTERNAL_TOKEN", "FIRST_ADMIN_PASSWORD", "KEYCLOAK_ADMIN_PASSWORD", "DB_PASSWORD"]:
                self.assertGreaterEqual(len(values[key]), 32)
                self.assertNotIn(values[key], public + realm)
            original = env.read_bytes()
            with self.assertRaises(FileExistsError):
                configure(*args)
            self.assertEqual(env.read_bytes(), original)

    def test_invalid_inputs_leave_no_configuration(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            with self.assertRaises(ValueError):
                configure(root, "http://app.example.org", "https://auth.example.org", "a@test.org")
            self.assertFalse(list(root.iterdir()))

    def test_demo_uses_viewer_identity_and_separate_paths(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            for name in ['.env.install.example', 'compose.install.yml',
                         'infrastructure/keycloak/opspilot-realm.json']:
                target = root / name
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_bytes((ROOT / name).read_bytes())
            env, mode = configure(root, 'http://localhost:8088', 'http://localhost:8080',
                                  'viewer@example.org', demo=True)
            self.assertEqual(env.name, '.env.install.demo-local')
            values = dict(line.split('=', 1) for line in env.read_text().splitlines())
            self.assertEqual(values['OPSPILOT_DEMO_ENABLED'], 'true')
            self.assertEqual(values['OPSPILOT_AI_ENABLED'], 'false')
            directory = root / values['INSTALL_CONFIG_DIR']
            user, = json.loads((directory / 'realm/opspilot-realm.json').read_text())['users']
            self.assertEqual(user['realmRoles'], ['opspilot-viewer'])
            self.assertTrue((directory / 'demo.sql').is_file())

    @unittest.skipUnless(os.getenv("TEST_INSTALL_LOGIN") == "1", "Requires the local Keycloak image")
    def test_first_login_requires_a_password_change(self):
        import re
        import secrets
        import subprocess
        import time
        from urllib.request import urlopen

        app = "http://localhost:8088"
        realm = prepare_install.build_realm(
            json.loads((ROOT / "infrastructure/keycloak/opspilot-realm.json").read_text()), app, "local")
        prepare_install.add_first_admin(realm, "owner@example.org")
        password = secrets.token_urlsafe(36)
        variable = realm["users"][0]["credentials"][0]["value"][2:-1]
        image = re.search(r"image: (quay.io/keycloak/keycloak:[\d.]+)",
                          (ROOT / "compose.install.yml").read_text())[1]
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder, "opspilot-realm.json")
            path.write_text(json.dumps(realm))
            session = subprocess.check_output([
                "docker", "run", "--rm", "--pull=never", "-d", "-p", "127.0.0.1::8080",
                "-e", variable, "-v", f"{path}:/opt/keycloak/data/import/opspilot-realm.json:ro",
                image, "start-dev", "--import-realm"
            ], text=True, env={**os.environ, variable:password}).strip()
            try:
                socket = subprocess.check_output(["docker", "port", session, "8080/tcp"], text=True)
                origin = "http://127.0.0.1:" + socket.strip().split(":")[-1]
                for _ in range(75):
                    try:
                        with urlopen(origin + "/realms/opspilot", timeout=3):
                            break
                    except OSError:
                        time.sleep(1)
                else:
                    self.fail("Keycloak did not start")
                subprocess.run(["node", "tests/login.mjs"], cwd=ROOT / "frontend", check=True,
                               env={**os.environ, "LOGIN_ORIGIN": origin, "LOGIN_TEMP_PASSWORD": password})
            finally:
                subprocess.run(["docker", "stop", "-t", "5", session], stdout=subprocess.DEVNULL, check=True)
