import unittest

from scripts.prepare_install import (
    validate_origins,
    build_runtime_config,
    build_realm,
)


class InstallConfigurationTests(unittest.TestCase):

    def test_local_origins(self):
        self.assertEqual(
            "local",
            validate_origins(
                "http://localhost:8088",
                "http://localhost:8080",
            ),
        )

    def test_server_origins(self):
        self.assertEqual(
            "server",
            validate_origins(
                "https://app.example.com",
                "https://auth.example.com",
            ),
        )

    def test_insecure_server_is_rejected(self):
        with self.assertRaises(ValueError):
            validate_origins(
                "http://app.example.com",
                "http://auth.example.com",
            )

    def test_same_server_origin_is_rejected(self):
        with self.assertRaises(ValueError):
            validate_origins(
                "https://app.example.com",
                "https://app.example.com",
            )

    def test_runtime_configuration(self):
        config = build_runtime_config(
            "https://auth.example.com"
        )

        self.assertEqual(
            config,
            {
                "keycloakUrl": "https://auth.example.com",
                "realm": "opspilot",
                "clientId": "opspilot-ui",
            },
        )

    def test_realm_removes_development_credentials(self):
        source = {
            "realm": "opspilot",
            "users": [
                {"username": "development-admin"}
            ],
            "clients": [
                {
                    "clientId": "opspilot-ui",
                    "secret": "development-secret",
                    "redirectUris": ["http://localhost:5173/*"],
                    "protocolMappers": [
                        {"name": "opspilot-api-audience"}
                    ],
                },
                {
                    "clientId": "opspilot-cli",
                    "secret": "development-cli-secret",
                },
            ],
        }

        result = build_realm(
            source,
            "https://app.example.com",
            "server",
        )

        self.assertNotIn("users", result)
        self.assertEqual("all", result["sslRequired"])
        self.assertEqual(1, len(result["clients"]))

        client = result["clients"][0]

        self.assertNotIn("secret", client)
        self.assertEqual(
            ["https://app.example.com/"],
            client["redirectUris"],
        )

        self.assertEqual(
            source["clients"][0]["protocolMappers"],
            client["protocolMappers"],
        )

        # Source template remains unchanged.
        self.assertIn("users", source)


if __name__ == "__main__":
    unittest.main()