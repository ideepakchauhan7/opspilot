"""A disposable Keycloak realm for the opt-in client credentials test."""
from datetime import datetime, timezone
import socket
import urllib.error
import uuid
import base64
import json
import os
from pathlib import Path
import secrets
import subprocess
import tempfile
import time
import unittest
import urllib.parse
import urllib.request

from scripts.prepare_install import build_realm
from scripts.provision_integration import provision


@unittest.skipUnless(os.environ.get("TEST_KEYCLOAK") == "1", "Requires the local Keycloak image")
class IntegrationClientTest(unittest.TestCase):

    def test_service_account(self):
        source = json.loads(Path("infrastructure/keycloak/opspilot-realm.json").read_text())
        realm = build_realm(source, "http://localhost:8088", "local")
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory, "opspilot-realm.json")
            path.write_text(json.dumps(realm))
            password = secrets.token_urlsafe(32)
            container = subprocess.check_output([
                "docker", "run", "--rm", "-d", "--pull=never", "-p", "127.0.0.1::8080",
                "-e", "KC_BOOTSTRAP_ADMIN_USERNAME=bootstrap",
                "-e", "KC_BOOTSTRAP_ADMIN_PASSWORD",
                "-v", f"{path}:/opt/keycloak/data/import/opspilot-realm.json:ro",
                "quay.io/keycloak/keycloak:26.8.3", "start-dev", "--import-realm",
            ], env=dict(os.environ, KC_BOOTSTRAP_ADMIN_PASSWORD=password), text=True).strip()
            try:
                port = subprocess.check_output(["docker", "port", container, "8080/tcp"],
                                               text=True).strip().split(":")[-1]
                origin = "http://127.0.0.1:" + port
                self.check_sender(origin, password)
            finally:
                subprocess.run(["docker", "stop", "-t", "5", container], check=True, stdout=subprocess.DEVNULL)

    def check_sender(self, origin, password):
        for _ in range(90):
            try:
                with urllib.request.urlopen(origin + "/realms/opspilot", timeout=2):
                    break
            except OSError as error:
                if isinstance(error, urllib.error.HTTPError):
                    error.close()
                time.sleep(1)
        else:
            self.fail("Keycloak did not start")

        def token(realm, **fields):
            endpoint = origin + "/realms/" + realm + "/protocol/openid-connect/token"
            data = urllib.parse.urlencode(fields).encode()
            with urllib.request.urlopen(endpoint, data, timeout=10) as response:
                return json.load(response)["access_token"]

        admin = token("master", client_id="admin-cli", username="bootstrap",
                      password=password, grant_type="password")
        sender = provision(origin, admin, "health-sender")
        with self.assertRaises(ValueError):
            provision(origin, admin, sender["clientId"])

        def read(path):
            req = urllib.request.Request(origin + "/admin/realms/opspilot" + path,
                                         headers={"Authorization": "Bearer " + admin})
            with urllib.request.urlopen(req, timeout=10) as response:
                return json.load(response)

        client, = read("/clients?clientId=health-sender")
        secret = read("/clients/" + client["id"] + "/client-secret")["value"]
        access = token("opspilot", client_id=sender["clientId"], client_secret=secret,
                       grant_type="client_credentials")
        claims = json.loads(base64.urlsafe_b64decode(access.split(".")[1] + "=="))
        self.assertEqual(sender["subjectId"], claims["sub"])
        self.assertEqual(sender["clientId"], claims["azp"])
        self.assertEqual(sender["clientId"], claims["client_id"])
        self.assertIn("opspilot-api", claims["aud"])
        self.assertIn("opspilot-integration", claims["realm_access"]["roles"])
        self.assertNotIn("opspilot-admin", claims["realm_access"]["roles"])

        self.check_api(origin, access, sender)

    def check_api(self, origin, access, sender):
        jar, = Path("backend/target").glob("opspilot-api-*.jar")
        password = secrets.token_urlsafe(32)
        container = subprocess.check_output([
            "docker", "run", "--rm", "--pull=never", "-d", "-p", "127.0.0.1::5432",
            "-e", "POSTGRES_PASSWORD", "postgres:17",
        ], env=dict(os.environ, POSTGRES_PASSWORD=password), text=True).strip()
        try:
            port = subprocess.check_output(["docker", "port", container, "5432/tcp"],
                                           text=True).strip().split(":")[-1]
            with socket.socket() as sock:
                sock.bind(("127.0.0.1", 0))
                api = "http://127.0.0.1:" + str(sock.getsockname()[1])
            env = {
                "PATH": os.environ["PATH"],
                "SERVER_ADDRESS": "127.0.0.1",
                "SERVER_PORT": api.split(":")[-1],
                "MANAGEMENT_SERVER_PORT": "0",
                "SPRING_BOOT_ADMIN_CLIENT_ENABLED": "false",
                "SPRING_DATASOURCE_URL": "jdbc:postgresql://127.0.0.1:" + port + "/postgres",
                "SPRING_DATASOURCE_USERNAME": "postgres",
                "SPRING_DATASOURCE_PASSWORD": password,
                "DB_PASSWORD": password,
                "OPSPILOT_JWT_ISSUER": origin + "/realms/opspilot",
                "OPSPILOT_MONITORING_ENABLED": "true",
                "OPSPILOT_AI_ENABLED": "false",
            }
            with tempfile.TemporaryFile() as log:
                process = subprocess.Popen(["java", "-jar", str(jar)], env=env,
                                           stdout=log, stderr=subprocess.STDOUT)
                try:
                    for _ in range(60):
                        if process.poll() is not None:
                            log.seek(0)
                            self.fail(log.read().decode()[-1600:])
                        try:
                            with socket.create_connection(("127.0.0.1", int(env["SERVER_PORT"])), timeout=1):
                                break
                        except OSError:
                            time.sleep(1)
                    else:
                        self.fail("OpsPilot did not start")
                    self.check_delivery(api, container, access, sender)
                finally:
                    process.terminate()
                    process.wait(timeout=45)
        finally:
            subprocess.run(["docker", "stop", "-t", "5", container], check=True, stdout=subprocess.DEVNULL)

    def check_delivery(self, api, container, access, sender):
        def sql(statement):
            return subprocess.check_output([
                "docker", "exec", "-i", container, "psql", "-U", "postgres", "-Atq",
                "-v", "ON_ERROR_STOP=1", "-v", "subject=" + sender["subjectId"]
            ], input=statement, text=True).strip()

        service = str(uuid.uuid4())
        sql(Path("backend/src/test/resources/project.sql").read_text() + f"""
            INSERT INTO monitored_services(id, project_id, service_key, display_name, environment)
            VALUES ('{service}', '00000000-0000-0000-0000-000000000002', 'checkout', 'Checkout', 'STAGING');
            INSERT INTO monitoring_policies(service_id, mode, enabled, interval_seconds,
                failure_threshold, recovery_threshold) VALUES ('{service}', 'PUSH', true, 10, 1, 1);
        """)
        payload = json.dumps({
            "eventId": str(uuid.uuid4()), "checkedAt": datetime.now(timezone.utc).isoformat(),
            "outcome": "HTTP_ERROR", "httpStatus": 503, "latencyMs": 23
        }).encode()

        def send():
            req = urllib.request.Request(api + "/api/v1/integrations/services/" + service + "/events",
                                         data=payload, headers={"Authorization": "Bearer " + access,
                                                                "Content-Type": "application/json"})
            with urllib.request.urlopen(req, timeout=10) as response:
                return json.load(response)["duplicate"]

        with self.assertRaises(urllib.error.HTTPError) as denied:
            send()
        self.assertEqual(403, denied.exception.code)
        denied.exception.close()
        sql(f"""
            INSERT INTO integration_service_grants(service_id, client_id, subject_id)
            VALUES ('{service}', 'health-sender', :'subject');
        """)
        self.assertFalse(send())
        self.assertTrue(send())
        self.assertEqual("1", sql(f"SELECT count(*) FROM incidents WHERE root_service_id = '{service}'"))
