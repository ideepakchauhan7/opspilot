"""Frozen controlled-fault rubric; reuse the existing FastAPI evaluator unchanged."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import evaluate_rca as runner

PATTERNS = {
    'DNS_CONFIGURATION': r'\bdns\b|name resolution|hostname|\bgaierror\b',
    'TLS_TRUST_FAILURE': r'certificate|\btls\b|\bssl\b',
    'UPSTREAM_UNAVAILABLE': r'(?:upstream|dependency|provider).{0,70}(?:unavail|fail|down|503|refus)|(?:unavail|fail|down).{0,70}(?:upstream|dependency|provider)',
    'BAD_DEPLOYMENT': r'deploy|\brollout\b|regression|division by zero|zerodivisionerror|new (?:release|build|version)|revision.?2',
    'THREAD_POOL_EXHAUSTION': r'(?:thread|worker).{0,50}(?:pool|exhaust|starv|saturat|queue)|pool.{0,50}(?:exhaust|saturat|capacity)'
}


def classify(text):
    lowered = text.lower()
    matches = [name for name, pattern in PATTERNS.items() if re.search(pattern, lowered)]
    if 'TLS_TRUST_FAILURE' in matches and re.search(r'expir|out.of.date', lowered):
        return 'WRONG_TLS_EXPIRY_DIAGNOSIS'
    return matches[0] if len(matches) == 1 else 'AMBIGUOUS' if matches else 'UNCLASSIFIED'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--dataset', type=Path, default=Path('../evaluations/controlled-cases.json'))
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--model', default='qwen2.5:1.5b')
    parser.add_argument('--ollama', default='http://127.0.0.1:11435')
    args = parser.parse_args()
    runner.classify = classify
    runner.evaluate(args)
    report = json.loads(args.output.read_text())
    report['kind'] = 'controlled-fault first-hypothesis category agreement'
    report['controlled_rubric_sha256'] = hashlib.sha256(Path(__file__).read_bytes()).hexdigest()
    report['controlled_rubric'] = PATTERNS
    report['limitations'] = [value for value in report['limitations'] if not value.startswith('five scenario families')]
    report['limitations'] += ['five fault families repeated ten times; not fifty independent incident mechanisms',
                             'one model response per case, no prompt tuning or retries; inherited sampling defaults',
                             'no independent human semantic grading; do not present the rubric score as production RCA accuracy']
    args.output.write_text(json.dumps(report, indent=2) + '\n')


if __name__ == '__main__': main()
