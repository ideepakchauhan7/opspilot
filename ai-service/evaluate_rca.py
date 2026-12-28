"""Evaluate first-hypothesis agreement through the existing FastAPI/Ollama path.

This is a small synthetic diagnostic test, not real-world root-cause accuracy.
Expected categories are never included in requests to the model.
"""
import argparse
from datetime import datetime, timezone
import hashlib
import json
from pathlib import Path
import re
import secrets
import time

import httpx
from fastapi.testclient import TestClient

from app.config import Settings
from app.main import create_app


# Frozen scoring rubric. Multiple matched categories are ambiguous and score as incorrect.
PATTERNS = {
    'DNS_FAILURE': r'\bdns\b|\bnxdomain\b|name resolution|hostname (?:lookup|resolution)',
    'TLS_EXPIRY': r'certificate|\bssl\b|\btls\b',
    'DB_POOL_EXHAUSTION': r'connection pool|pool exhaust|pooled connection|pool saturation|database connection(?:s)? (?:exhaust|limit|saturat)',
    'UPSTREAM_OUTAGE': r'(?:upstream|provider|dependency|downstream).{0,65}(?:outage|unavailable|failure|failed|down\b)|(?:outage|failure).{0,65}(?:upstream|provider|dependency)',
    'DEPLOYMENT_REGRESSION': r'\bdeploy\w*|\brollout\b|\bregression\b|\bnew (?:build|release|version)\b|application (?:build|release|version)'
}


def classify(text):
    matches = [name for name, pattern in PATTERNS.items() if re.search(pattern, text.lower())]
    return matches[0] if len(matches) == 1 else 'AMBIGUOUS' if matches else 'UNCLASSIFIED'


def evaluate(args):
    if args.output.exists():
        raise FileExistsError('Choose a fresh output path')
    dataset = json.loads(args.dataset.read_text())
    token = secrets.token_urlsafe(32)
    settings = Settings(internal_token=token, ollama_url=args.ollama,
                        ollama_models=args.model, timeout_seconds=30, max_concurrent_requests=1)
    report = {'kind': 'synthetic first-hypothesis category agreement',
              'dataset_sha256': hashlib.sha256(args.dataset.read_bytes()).hexdigest(),
              'scorer_sha256': hashlib.sha256(Path(__file__).read_bytes()).hexdigest(),
              'model': args.model, 'timeout_seconds': 30,
              'scoring': 'first hypothesis only; multiple category matches incorrect; fallbacks incorrect; no retries',
              'limitations': [dataset['scope'], dataset['evidence_mode'],
                  'unranked hypothesis list; list order is not a calibrated rank',
                  'regex rubric measures category agreement and requires human review for semantic accuracy',
                  'five scenario families, four variants each; no real-incident accuracy claim'],
              'started_at': datetime.now(timezone.utc).isoformat(), 'cases': []}
    with httpx.Client(trust_env=False, timeout=120) as client:
        report['ollama_version'] = client.get(args.ollama + '/api/version').json()
        models = client.get(args.ollama + '/api/tags').json()['models']
        report['model_metadata'] = next(model for model in models if model['name'] == args.model)
        # Warm model loading is outside scored cases. No diagnostic example is used as warmup.
        warm = client.post(args.ollama + '/api/generate', json={'model': args.model, 'prompt': '', 'stream': False})
        warm.raise_for_status()
    with TestClient(create_app(settings)) as client:
        for case in dataset['cases']:
            start = time.perf_counter()
            response = client.post('/internal/v1/investigate', json=case['context'], headers={
                'X-Internal-Token': token, 'X-AI-Provider': 'OLLAMA', 'X-AI-Model': args.model})
            response.raise_for_status()
            output = response.json()
            hypotheses = output['analysis']['hypotheses']
            first = hypotheses[0]['text'] if hypotheses else ''
            predicted = classify(first) if output['mode'] == 'LLM' else 'FALLBACK'
            item = {'id': case['id'], 'expected_category': case['expected_category'],
                    'predicted_category': predicted, 'first_hypothesis': first,
                    'mode': output['mode'], 'correct': predicted == case['expected_category'],
                    'seconds': time.perf_counter() - start, 'response': output}
            report['cases'].append(item)
            print(json.dumps({key: item[key] for key in ['id','mode','predicted_category','correct','seconds']}), flush=True)
            # Persist partial observations if execution is interrupted. Never label an incomplete run complete.
            report['status'] = 'incomplete'
            args.output.parent.mkdir(parents=True, exist_ok=True)
            args.output.write_text(json.dumps(report, indent=2) + '\n')
    cases = report['cases']
    correct = sum(item['correct'] for item in cases)
    llm = sum(item['mode'] == 'LLM' for item in cases)
    report.update({'status': 'complete', 'labeled_synthetic_scenarios': len(cases),
                   'correct_first_hypothesis_categories': correct,
                   'first_hypothesis_agreement_percent': 100 * correct / len(cases),
                   'llm_response_coverage_percent': 100 * llm / len(cases),
                   'fallbacks': len(cases) - llm,
                   'conditional_llm_agreement_percent': 100 * correct / llm if llm else None,
                   'finished_at': datetime.now(timezone.utc).isoformat()})
    args.output.write_text(json.dumps(report, indent=2) + '\n')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--dataset', type=Path, default=Path('../evaluations/rca-synthetic-cases.json'))
    parser.add_argument('--model', default='qwen2.5:1.5b')
    parser.add_argument('--ollama', default='http://127.0.0.1:11435')
    parser.add_argument('--output', type=Path, required=True)
    evaluate(parser.parse_args())
