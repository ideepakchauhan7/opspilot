import copy
import json
import os
import re

from pathlib import Path
from urllib.parse import urlsplit


LOCAL_ORIGINS = (
    "http://localhost:8088",
    "http://localhost:8080",
)


def validate_origins(app_origin, auth_origin):
    if (app_origin, auth_origin) == LOCAL_ORIGINS:
        return "local"

    for value in (app_origin, auth_origin):
        parsed = urlsplit(value)

        if (
            parsed.scheme != "https"
            or not parsed.hostname
            or parsed.netloc != parsed.hostname
            or parsed.path
            or parsed.query
            or parsed.fragment
        ):
            raise ValueError(
                "Server deployment requires HTTPS domain origins"
            )

        if not re.fullmatch(
            r"(?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\.)+"
            r"[a-z][a-z0-9-]*",
            parsed.hostname,
        ):
            raise ValueError("Invalid server domain")

    if app_origin == auth_origin:
        raise ValueError(
            "Application and authentication origins must differ"
        )

    return "server"


def build_runtime_config(auth_origin):
    return {
        "keycloakUrl": auth_origin,
        "realm": "opspilot",
        "clientId": "opspilot-ui",
    }


def build_realm(source, app_origin, mode):
    realm = copy.deepcopy(source)

    if realm.get("realm") != "opspilot":
        raise ValueError("Unexpected realm name")

    # Never distribute local development users
    # or installation-specific identity credentials.
    for key in (
        "users",
        "federatedUsers",
        "smtpServer",
        "identityProviders",
        "identityProviderMappers",
    ):
        realm.pop(key, None)

    realm["registrationAllowed"] = False
    realm["resetPasswordAllowed"] = False
    realm["sslRequired"] = (
        "none" if mode == "local" else "all"
    )

    clients = [
        client
        for client in realm.get("clients", [])
        if client.get("clientId") in (
            "opspilot-ui",
            "opspilot-api",
        )
    ]

    ui_client = next(
        (
            client
            for client in clients
            if client.get("clientId") == "opspilot-ui"
        ),
        None,
    )

    if ui_client is None:
        raise ValueError("OpsPilot browser client is missing")

    ui_client.update({
        "publicClient": True,
        "standardFlowEnabled": True,
        "directAccessGrantsEnabled": False,
        "implicitFlowEnabled": False,
        "serviceAccountsEnabled": False,
        "redirectUris": [f"{app_origin}/"],
        "webOrigins": [app_origin],
    })

    attributes = ui_client.setdefault("attributes", {})
    attributes["pkce.code.challenge.method"] = "S256"
    attributes["post.logout.redirect.uris"] = (
        f"{app_origin}/"
    )

    for client in clients:
        client.pop("secret", None)

        if client.get("clientId") == "opspilot-api":
            client["standardFlowEnabled"] = False
            client["directAccessGrantsEnabled"] = False
            client["implicitFlowEnabled"] = False
            client["serviceAccountsEnabled"] = False

    realm["clients"] = clients

    if "client" in realm.get("roles", {}):
        realm["roles"]["client"] = {
            key: value
            for key, value in realm["roles"]["client"].items()
            if key in ("opspilot-ui", "opspilot-api")
        }

    return realm


def add_first_admin(realm, email):
    """Only new installations opt in. Keycloak expands the placeholder at import."""
    if not email:
        return
    if not re.fullmatch(r"[A-Za-z0-9._+-]+@[A-Za-z0-9.-]+[.][A-Za-z]{2,63}", email):
        raise ValueError("Enter a valid administrator email")
    realm["users"] = [{
        "username": "opspilot-admin",
        "firstName": "OpsPilot",
        "lastName": "Administrator",
        "enabled": True,
        "email": email,
        "emailVerified": False,
        "realmRoles": ["opspilot-admin"],
        "credentials": [{
            "type": "password",
            "value": "${OPSPILOT_FIRST_PASSWORD}",
            "temporary": True,
        }],
        "requiredActions": ["UPDATE_PASSWORD"],
    }]


def main():
    app_origin = os.environ["APP_ORIGIN"]
    auth_origin = os.environ["AUTH_ORIGIN"]

    mode = validate_origins(app_origin, auth_origin)

    source = json.loads(
        Path("/input/realm.json").read_text(
            encoding="utf-8"
        )
    )

    output = Path("/output")
    realm_directory = output / "realm"

    realm_directory.mkdir(
        parents=True,
        exist_ok=True,
    )

    runtime_config = build_runtime_config(
        auth_origin
    )

    realm = build_realm(
        source, app_origin, mode
    )

    add_first_admin(realm, os.environ.get("FIRST_ADMIN_EMAIL"))

    (output / "runtime-config.json").write_text(
        json.dumps(runtime_config, indent=2),
        encoding="utf-8",
    )

    (
        realm_directory / "opspilot-realm.json"
    ).write_text(
        json.dumps(realm, indent=2),
        encoding="utf-8",
    )

    print(f"Prepared {mode} configuration")


if __name__ == "__main__":
    main()