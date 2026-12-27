"""Check that stable releases carry matching, successful local benchmark evidence."""
import hashlib
import json


def source_digest(root):
    paths = sorted([root / 'backend/pom.xml',
                    *(path for path in (root / 'backend/src/main').rglob('*') if path.is_file())])
    return hashlib.sha256(b''.join(path.relative_to(root).as_posix().encode() + b'\x00' + path.read_bytes()
                                   for path in paths)).hexdigest()


def check_evidence(root):
    report = json.loads((root / 'benchmarks/local-reference.json').read_text())
    if report.get('status') != 'passed':
        raise ValueError('Stable release requires a passing benchmark report')
    if report.get('backend_source_sha256') != source_digest(root):
        raise ValueError('Benchmark evidence does not match backend sources')
    if report.get('harness_sha256') != hashlib.sha256((root / 'scripts/benchmark.py').read_bytes()).hexdigest():
        raise ValueError('Benchmark evidence does not match the harness')
    expected = {(name, concurrency, repeat) for name in [
        'read_services', 'read_incidents', 'push_unique_events', 'push_outage_recovery_cycles']
        for concurrency in [1, 4, 8] for repeat in [1, 2, 3]}
    cases = report.get('cases', [])
    actual = {(case['name'], case['concurrency'], case['repeat']) for case in cases}
    if actual != expected or len(cases) != len(expected):
        raise ValueError('Benchmark matrix is incomplete')
    for case in cases:
        budget = 250 if case['name'].startswith('read_') else 500
        if case['seconds'] < 5 or case['requests'] <= 0 or case['errors'] or case['latency_ms']['p95'] > budget:
            raise ValueError('Benchmark case failed the local smoke budget')
    correctness = report['correctness']
    if any(correctness.get(name) != 'passed' for name in ['32_concurrent_retries_one_event',
            'failure_3_recovery_2_single_incident', 'anonymous', 'wrong_project']):
        raise ValueError('Benchmark correctness checks did not pass')
    if correctness.get('preview_upgrade_records_and_identity', {}).get('status') != 'passed':
        raise ValueError('Preview upgrade evidence is required')
    accounting = correctness.get('event_monitor_accounting', {})
    if accounting.get('events', 0) <= 0 or accounting.get('events') != accounting.get('checks'):
        raise ValueError('Event accounting evidence is inconsistent')
    scheduler = report.get('scheduler', [])
    if {(case['parallelism'], case['repeat']) for case in scheduler} != {(1, 1), (1, 2), (4, 1), (4, 2)}:
        raise ValueError('Scheduler evidence is incomplete')
    if any(not case['all_observations_persisted'] or case['observed_max_in_flight'] != case['parallelism']
           for case in scheduler):
        raise ValueError('Scheduler correctness evidence is inconsistent')
    return report
