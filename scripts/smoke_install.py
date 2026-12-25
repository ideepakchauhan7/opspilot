import argparse
import json
import time

from urllib.error import HTTPError
from urllib.request import urlopen


def request(url):
    try:
        with urlopen(url, timeout=5) as response:
            return response.status, response.read()

    except HTTPError as exc:
        return exc.code, b""


def expect(actual, expected, name):
    if actual != expected:
        raise RuntimeError(
            f"{name}: expected {expected}, got {actual}"
        )

    print(f"PASS: {name}")


def wait_for_health(app_origin):
    for _ in range(60):
        try:
            status, body = request(
                f"{app_origin}/actuator/health"
            )

            if (
                status == 200
                and json.loads(body).get("status") == "UP"
            ):
                return

        except (OSError, ValueError):
            pass

        time.sleep(3)

    raise RuntimeError("Backend failed to become ready")


def main():
    parser = argparse.ArgumentParser()

    parser.add_argument(
        "--app",
        default="http://localhost:8088",
    )

    parser.add_argument(
        "--auth",
        default="http://localhost:8080",
    )

    args = parser.parse_args()

    app = args.app.rstrip("/")
    auth = args.auth.rstrip("/")

    wait_for_health(app)

    print("PASS: Backend readiness")

    status, _ = request(f"{app}/")
    expect(status, 200, "Frontend")

    status, body = request(
        f"{app}/runtime-config.json"
    )

    expect(status, 200, "Runtime configuration")

    config = json.loads(body)

    expect(
        config["keycloakUrl"],
        auth,
        "Authentication URL",
    )

    status, body = request(
        f"{auth}/realms/opspilot/"
        ".well-known/openid-configuration"
    )

    expect(status, 200, "OIDC discovery")

    discovery = json.loads(body)

    expect(
        discovery["issuer"],
        f"{auth}/realms/opspilot",
        "Public token issuer",
    )

    status, _ = request(
        f"{app}/api/v1/services"
    )

    expect(status, 401, "Unauthenticated API blocked")

    status, _ = request(
        f"{app}/actuator/prometheus"
    )

    expect(status, 404, "Private metrics blocked")

    status, _ = request(f"{auth}/admin/")

    expect(status, 404, "Identity admin console blocked")

    print("Installation smoke tests passed")


if __name__ == "__main__":
    main()