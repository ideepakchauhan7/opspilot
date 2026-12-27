"""Interactive setup for a new OpsPilot installation. Run from the checkout."""
import argparse
import base64
import json
import os
from pathlib import Path
import re
import secrets
import subprocess
import sys

if __package__:
    from . import prepare_install, demo_data
else:
    import prepare_install
    import demo_data


ROOT = Path(__file__).resolve().parents[1]


def configure(root, app, auth, email, demo=False):
    mode = prepare_install.validate_origins(app, auth)
    template = (root / ".env.install.example").read_text()
    source = json.loads((root / "infrastructure/keycloak/opspilot-realm.json").read_text())
    realm = prepare_install.build_realm(source, app, mode)
    prepare_install.add_first_admin(realm, email)
    if not email or not re.fullmatch(r"https?://[a-z0-9.:-]+", app) or not re.fullmatch(r"https?://[a-z0-9.:-]+", auth):
        raise ValueError("Check the admin email and both origins")

    if demo:
        user = realm['users'][0]
        user['id'] = demo_data.SUBJECT
        user['realmRoles'] = ['opspilot-viewer']
    label = 'demo-' + mode if demo else mode
    env = root / f".env.install.{label}"
    directory = root / "infrastructure/generated" / label
    if env.exists() or directory.exists():
        raise FileExistsError("Installation exists. Keep the original environment and generated files.")
    values = {
        "APP_ORIGIN": app, "AUTH_ORIGIN": auth,
        "INSTALL_CONFIG_DIR": "./" + directory.relative_to(root).as_posix(),
        "FIRST_ADMIN_EMAIL": email, "AI_ALLOW_OPENAI": "false",
        "AI_ENCRYPTION_KEY": base64.b64encode(secrets.token_bytes(32)).decode()
    }
    for name in re.findall(r"^(\w+_PASSWORD|AI_INTERNAL_TOKEN)=", template, re.M):
        values[name] = secrets.token_urlsafe(36)
    required = set(re.findall(r"\$\{(\w+):\?", (root / "compose.install.yml").read_text()))
    if required - values.keys() or not values.get("FIRST_ADMIN_PASSWORD"):
        raise ValueError("Installer template is missing required inputs")
    exported = (set(values) | {'OPSPILOT_DEMO_ENABLED', 'OPSPILOT_AI_ENABLED',
                              'OPSPILOT_MONITORING_ENABLED'}) & os.environ.keys()
    if exported:
        raise ValueError("Unset exported installation variables before generating credentials: "
                         + ", ".join(sorted(exported)))
    if demo:
        values.update(OPSPILOT_DEMO_ENABLED='true', OPSPILOT_AI_ENABLED='false',
                      OPSPILOT_MONITORING_ENABLED='false')
    lines = [key + "=" + value for key, value in values.items()]
    with open(env, "x", opener=lambda path, flags: os.open(path, flags, 0o600)) as stream:
        stream.write("\n".join(lines) + "\n")

    # Only the generated subdirectory and runtime JSON are mounted for container reads.
    directory.mkdir(mode=0o700, parents=True)
    (directory / "realm").mkdir()
    (directory / "realm/opspilot-realm.json").write_text(json.dumps(realm, indent=2))
    (directory / "runtime-config.json").write_text(json.dumps(prepare_install.build_runtime_config(auth), indent=2))
    if demo:
        (directory / 'demo.sql').write_text(demo_data.seed(auth + '/realms/opspilot'))
    return env, mode


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", action="store_true", help="Use two public HTTPS domain origins")
    parser.add_argument("--email", help="First administrator email")
    parser.add_argument("--start", action="store_true", help="Build, start and check the installation")
    parser.add_argument("--demo", action="store_true", help="Prepare a separate read-only synthetic demo")
    args = parser.parse_args()
    if args.server:
        app = input("Application origin (https://...): ").strip()
        auth = input("Keycloak origin (https://...): ").strip()
    else:
        app, auth = "http://localhost:8088", "http://localhost:8080"
    email = args.email or input("First administrator email: ").strip()
    env, mode = configure(ROOT, app, auth, email, args.demo)
    compose = ["docker", "compose", "--env-file", env.name, "-f", "compose.install.yml",
               "-f", f"compose.install.{mode}.yml"]
    if args.demo:
        compose[2:2] = ['-p', 'opspilot-demo']
    print(f"Saved private credentials in {env.name}. Back up this file separately.")
    print("Start or retry with", " ".join(compose + ["up", "-d", "--build"]))
    print(f"Open {app}, sign in as opspilot-admin using FIRST_ADMIN_PASSWORD and change it.")
    if args.demo:
        print("Demo access is read-only. The Synthetic demo workspace contains sample records.")
        if not args.start:
            print("After startup and migrations, import the generated demo.sql into the demo postgres container.")
    else:
        print("Create a workspace, then create a project and register your first service.")
    if args.start:
        subprocess.run(compose + ["config", "--quiet"], cwd=ROOT, check=True)
        subprocess.run(compose + ["up", "-d", "--build"], cwd=ROOT, check=True)
        subprocess.run([sys.executable, "scripts/smoke_install.py", "--app", app, "--auth", auth],
                       cwd=ROOT, check=True)
        if args.demo:
            directory = ROOT / 'infrastructure/generated' / ('demo-' + mode)
            subprocess.run(compose + ['exec', '-T', 'postgres', 'psql', '-U', 'opspilot',
                                      '-d', 'opspilot', '-v', 'ON_ERROR_STOP=1'],
                           cwd=ROOT, input=(directory / 'demo.sql').read_bytes(), check=True)


if __name__ == "__main__":
    try:
        main()
    except (ValueError, OSError, subprocess.CalledProcessError) as error:
        sys.exit(str(error))
