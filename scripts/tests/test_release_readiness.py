import hashlib
import json
from pathlib import Path
import tempfile
import unittest

from scripts.release_readiness import check_evidence, source_digest


class ReleaseReadinessTest(unittest.TestCase):
    def test_complete_evidence_then_changed_source_errors_and_missing_cases(self):
        # Artificial values test the gate only. They are not benchmark results.
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / 'backend/src/main').mkdir(parents=True)
            (root / 'backend/pom.xml').write_text('fixture')
            (root / 'scripts').mkdir()
            (root / 'scripts/benchmark.py').write_text('fixture')
            (root / 'benchmarks').mkdir()
            report = {'status': 'passed', 'backend_source_sha256': source_digest(root),
                'harness_sha256': hashlib.sha256(b'fixture').hexdigest(),
                'cases': [{'name': name, 'concurrency': concurrency, 'repeat': repeat,
                           'seconds': 5, 'requests': 1, 'errors': {}, 'latency_ms': {'p95': 1}}
                          for name in ['read_services', 'read_incidents', 'push_unique_events',
                                       'push_outage_recovery_cycles']
                          for concurrency in [1, 4, 8] for repeat in [1, 2, 3]],
                'correctness': {name: 'passed' for name in ['32_concurrent_retries_one_event',
                    'failure_3_recovery_2_single_incident', 'anonymous', 'wrong_project']},
                'scheduler': [{'parallelism': parallelism, 'repeat': repeat,
                    'observed_max_in_flight': parallelism, 'all_observations_persisted': True}
                    for parallelism in [1, 4] for repeat in [1, 2]]}
            report['correctness'].update({'preview_upgrade_records_and_identity': {'status': 'passed'},
                                         'event_monitor_accounting': {'events': 1, 'checks': 1}})
            path = root / 'benchmarks/local-reference.json'
            def save(): path.write_text(json.dumps(report))
            save()
            self.assertEqual(check_evidence(root)['status'], 'passed')
            (root / 'backend/pom.xml').write_text('changed')
            with self.assertRaisesRegex(ValueError, 'backend sources'):
                check_evidence(root)
            (root / 'backend/pom.xml').write_text('fixture')
            report['cases'][0]['errors'] = {'HTTP_500': 1}
            save()
            with self.assertRaisesRegex(ValueError, 'smoke budget'):
                check_evidence(root)
            report['cases'].pop()
            save()
            with self.assertRaisesRegex(ValueError, 'matrix'):
                check_evidence(root)
