import json
import sys

from pathlib import Path

domain = sys.argv[1]

if not domain or "/" in domain or ":" in domain:
    raise ValueError("Provide a domain hostname only")

origin = f"https://{domain}"

source = Path(
    "infrastructure/keycloak/opspilot-realm.json"
)

realm = json.loads(source.read_text())

realm["sslRequired"] = "external"

realm["clients"] = [
    client
    for client in realm["clients"]
    if client["clientId"] == "opspilot-ui"
]

client = realm["clients"][0]

client["redirectUris"] = [origin + "/"]

client["webOrigins"] = [origin]

client.setdefault("attributes", {})[
    "post.logout.redirect.uris"
] = origin + "/"

destination = Path(
    "infrastructure/keycloak-production/opspilot-realm.json"
)

destination.parent.mkdir(
    parents=True,
    exist_ok=True
)

destination.write_text(
    json.dumps(realm, indent=2)
)

print(f"Production realm generated for {origin}")