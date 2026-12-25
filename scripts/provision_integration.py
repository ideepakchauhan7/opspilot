"""Provision one confidential OpsPilot sender on an existing Keycloak realm."""

import argparse
import getpass
import json
import re
from urllib.error import HTTPError
from urllib.parse import urlsplit
from urllib.request import HTTPRedirectHandler, Request, build_opener


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


def provision(origin, token, client_id):
    url = urlsplit(origin)
    if not url.hostname or url.username or url.password or url.query or url.fragment:
        raise ValueError("Invalid Keycloak origin")
    if url.scheme != "https" and not (
        url.scheme == "http" and url.hostname in ("127.0.0.1", "localhost", "::1")
    ):
        raise ValueError("Use HTTPS or a loopback port forward")
    if not re.fullmatch(r"[a-z][a-z0-9-]{2,63}", client_id):
        raise ValueError("Choose a lowercase client ID with 3 to 64 letters, digits or dashes")

    admin = origin.rstrip("/") + "/admin/realms/opspilot"
    opener = build_opener(NoRedirect())

    def request(path, body=None):
        req = Request(admin + path, headers={
            "Authorization": "Bearer " + token,
            "Content-Type": "application/json",
        }, data=None if body is None else json.dumps(body).encode())
        with opener.open(req, timeout=15) as response:
            data = response.read()
            if data:
                return json.loads(data)

    query = "/clients?clientId=" + client_id
    if request(query):
        raise ValueError("Client already exists. Choose a new ID to avoid changing its access.")

    role_name = "opspilot-integration"
    try:
        role = request("/roles/" + role_name)
    except HTTPError as error:
        if error.code != 404:
            raise
        error.close()
        request("/roles", {"name": role_name})
        role = request("/roles/" + role_name)

    request("/clients", {
        "clientId": client_id,
        "protocol": "openid-connect",
        "publicClient": False,
        "clientAuthenticatorType": "client-secret",
        "standardFlowEnabled": False,
        "implicitFlowEnabled": False,
        "directAccessGrantsEnabled": False,
        "serviceAccountsEnabled": True,
        "fullScopeAllowed": False,
        "protocolMappers": [{
            "name": "opspilot-api-audience",
            "protocol": "openid-connect",
            "protocolMapper": "oidc-audience-mapper",
            "config": {
                "included.custom.audience": "opspilot-api",
                "access.token.claim": "true",
                "id.token.claim": "false",
            },
        }, {
            "name": "opspilot-client-id",
            "protocol": "openid-connect",
            "protocolMapper": "oidc-hardcoded-claim-mapper",
            "config": {
                "claim.name": "client_id",
                "claim.value": client_id,
                "jsonType.label": "String",
                "access.token.claim": "true",
                "id.token.claim": "false",
            },
        }],
    })
    client, = request(query)
    path = "/clients/" + client["id"]
    account = request(path + "/service-account-user")
    request(path + "/scope-mappings/realm", [role])
    request("/users/" + account["id"] + "/role-mappings/realm", [role])
    return {"clientId": client_id, "subjectId": account["id"]}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("origin")
    parser.add_argument("client_id")
    args = parser.parse_args()
    credential = getpass.getpass("Keycloak admin bearer token: ")
    print(json.dumps(provision(args.origin, credential, args.client_id)))
