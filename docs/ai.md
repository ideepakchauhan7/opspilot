# AI providers and credentials

Rules-based analysis is the default and runs locally without an AI account. Project admins can choose RULES, a local OLLAMA model or an explicitly enabled OPENAI provider in AI settings. Each new investigation resolves the selected project's current settings. Missing settings inherit the installation's deployment mode.

## Local inference

Configure AI_OLLAMA_URL to an Ollama origin reachable from the AI container. Set AI_OLLAMA_MODELS to a comma-separated list of installed model identifiers. Select an exact approved identifier in the dashboard. For an Ollama service on the internal application network, the origin can be `http://ollama:11434`.

The operator supplies and connects the local inference service. The standard installation uses isolated internal networks. Model downloads and inference resource requirements depend on the selected model and host.

## Optional external provider

OpenAI requires AI_ALLOW_OPENAI=true on the backend and Python service, backend AI_ENCRYPTION_KEY and operator-configured outbound connectivity. This sends investigation evidence to an external provider and can incur provider charges. Rules and local inference remain available without that service.

Generate a random 32-byte Base64 encryption key once, store it separately from PostgreSQL and retain it across restarts.

```sh
openssl rand -base64 32
```

The guided installer generates AI_ENCRYPTION_KEY along with the independent AI_INTERNAL_TOKEN. Losing the encryption key requires replacement of stored provider credentials. Before changing the deployment encryption key, switch affected projects to rules, replace the key and resubmit their credentials. Provider-side revocation is separate from removing a stored key.

## Credential handling

The backend uses AES-256-GCM with a fresh nonce for each credential write. Project ID, provider and model are authenticated with the ciphertext. The settings API returns a configured flag. It accepts the replacement credential on PUT and clears it when changing to a provider without a key.

The backend decrypts credentials for an investigation and passes the key in the internal request's Authorization header. Keys stay outside the evidence prompt. Configure a trusted HTTPS AI_SERVICE_URL when the AI service runs across hosts or an untrusted network. The Compose default uses HTTP within the private network. Keep authorization-header and request-body logging disabled.

## Investigation and fallback

The backend checks the user's realm role, project permission and incident ownership before collecting evidence. Free-text incident descriptions are excluded by default. The existing `opspilot.ai.include-free-text` backend setting controls their inclusion.

The AI service authenticates the internal token, limits concurrent model calls and validates evidence references. Busy providers, invalid model output, unavailable models and provider errors produce a rule-based fallback with a warning. Missing encryption material, disabled external access and an unreachable AI service return 503 from the backend.

The result contains a summary, hypotheses, next steps, limitations and supplied evidence. It supports an engineer's investigation. Root cause remains unconfirmed until independently verified.

## Settings API

With realm ADMIN and project ADMIN, use GET, PUT or DELETE `/api/v1/projects/{projectId}/ai`. PUT replaces the complete settings. DELETE restores the deployment default, which may use an external provider if the operator configured it.

```json
{"provider":"RULES"}
```

```json
{"provider":"OLLAMA","model":"<approved-model>"}
```

```json
{"provider":"OPENAI","model":"<model-id>","apiKey":"<replacement-key>"}
```

Enter keys through a trusted client. Avoid secrets in command history, project files and logs.
