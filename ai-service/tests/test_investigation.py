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

def test_project_ollama_uses_only_operator_approved_models(monkeypatch):
    from app.schemas import InvestigationContext
    import httpx

    analysis = rule_based_analysis(InvestigationContext.model_validate(CONTEXT))
    calls = []

    def chat(url, **kwargs):
        calls.append((url, kwargs["json"]))
        return httpx.Response(200, request=httpx.Request("POST", url), json={
            "message": {"content": analysis.model_dump_json()}
        })

    monkeypatch.setattr("app.analyzer.httpx.post", chat)
    settings = Settings(internal_token=TOKEN, ollama_url="http://ollama:11434",
                        ollama_models="local:small", allow_openai=False)
    with TestClient(create_app(settings)) as client:
        def send(provider, model):
            return client.post("/internal/v1/investigate", json=CONTEXT, headers={
                **HEADERS, "X-AI-Provider": provider, "X-AI-Model": model
            }).json()["mode"]

        assert send("OLLAMA", "local:small") == "LLM"
        assert send("OLLAMA", "unapproved") == "RULE_BASED_FALLBACK"
        assert send("RULES", "") == "RULE_BASED"
        assert send("UNKNOWN", "local:small") == "RULE_BASED_FALLBACK"
        assert len(calls) == 1
        url, body = calls[0]
        assert url == "http://ollama:11434/api/chat"
        assert body["model"] == "local:small"
        assert TOKEN not in str(body)


def test_project_credentials_are_request_scoped_and_redacted(monkeypatch, caplog):
    import app.analyzer as analyzer

    used = []
    closed = []

    class FakeAnalyzer:
        def __init__(self, settings, key):
            self.key = key
            used.append((settings.model, key))

        def __call__(self, context):
            result = rule_based_analysis(context)
            if self.key == "test-second-secret":
                result.summary.text = self.key
            return result

        def close(self):
            closed.append(self.key)

    monkeypatch.setattr(analyzer, "OpenAIAnalyzer", FakeAnalyzer)
    headers = {**HEADERS, "X-AI-Provider": "OPENAI", "X-AI-Model": "test-model"}
    disabled = Settings(internal_token=TOKEN, allow_openai=False)
    with TestClient(create_app(disabled)) as client:
        response = client.post("/internal/v1/investigate", json=CONTEXT, headers={
            **headers, "Authorization": "Bearer test-first-secret"
        })
        assert response.json()["mode"] == "RULE_BASED_FALLBACK"
        assert used == []

    with TestClient(create_app(Settings(internal_token=TOKEN, allow_openai=True))) as client:
        for key, mode in [("test-first-secret", "LLM"), ("test-second-secret", "RULE_BASED_FALLBACK")]:
            response = client.post("/internal/v1/investigate", json=CONTEXT, headers={
                **headers, "Authorization": "Bearer " + key
            })
            assert response.json()["mode"] == mode
            assert key not in response.text
            assert key not in caplog.text
        assert used == [("test-model", "test-first-secret"), ("test-model", "test-second-secret")]
        assert closed == ["test-first-secret", "test-second-secret"]
        assert client.post("/internal/v1/investigate", json=CONTEXT, headers=HEADERS).json()["mode"] == "RULE_BASED"
