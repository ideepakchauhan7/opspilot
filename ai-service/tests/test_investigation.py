from fastapi.testclient import TestClient

from app.analyzer import rule_based_analysis
from app.config import Settings
from app.main import create_app
from app.schemas import Claim


TOKEN = "test-only-internal-token-12345"

HEADERS = {
    "X-Internal-Token": TOKEN
}

CONTEXT = {
    "incidentId": "11111111-1111-4111-8111-111111111111",
    "evidence": [
        {
            "id": "E1",
            "kind": "INCIDENT",
            "text": "Payment service incident"
        },
        {
            "id": "E2",
            "kind": "HEALTH",
            "text": "status=DOWN; outcome=HTTP_ERROR; HTTP=503"
        }
    ]
}


def client_for(mode="rules", provider=None):

    return TestClient(
        create_app(
            Settings(
                internal_token=TOKEN,
                mode=mode
            ),
            provider=provider
        )
    )


def test_rule_based_investigation():

    with client_for() as client:

        response = client.post(
            "/internal/v1/investigate",
            json=CONTEXT,
            headers=HEADERS
        )

        assert response.status_code == 200

        data = response.json()

        assert data["mode"] == "RULE_BASED"

        assert len(data["analysis"]["hypotheses"]) == 1

        assert (
            data["analysis"]["hypotheses"][0]["evidenceIds"]
            == ["E2"]
        )


def test_reject_unauthorized_request():

    with client_for() as client:

        response = client.post(
            "/internal/v1/investigate",
            json=CONTEXT
        )

        assert response.status_code == 401


def test_provider_failure_uses_fallback():

    def unavailable(context):
        raise TimeoutError("Simulated provider timeout")

    with client_for("openai", unavailable) as client:

        response = client.post(
            "/internal/v1/investigate",
            json=CONTEXT,
            headers=HEADERS
        )

        assert response.status_code == 200

        assert response.json()["mode"] == (
            "RULE_BASED_FALLBACK"
        )


def test_invalid_evidence_reference_uses_fallback():

    def bad_provider(context):

        result = rule_based_analysis(context)

        result.summary = Claim(
            text="Unsupported explanation",
            evidenceIds=["E999"]
        )

        return result

    with client_for("openai", bad_provider) as client:

        response = client.post(
            "/internal/v1/investigate",
            json=CONTEXT,
            headers=HEADERS
        )

        assert response.status_code == 200

        assert response.json()["mode"] == (
            "RULE_BASED_FALLBACK"
        )


def test_valid_provider_response():

    with client_for(
        "openai",
        rule_based_analysis
    ) as client:

        response = client.post(
            "/internal/v1/investigate",
            json=CONTEXT,
            headers=HEADERS
        )

        assert response.status_code == 200

        assert response.json()["mode"] == "LLM"