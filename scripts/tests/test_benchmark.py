import threading
import time
import unittest
from urllib.error import HTTPError

from scripts.benchmark import measure, percentile


class BenchmarkTest(unittest.TestCase):
    def test_nearest_rank_percentiles_do_not_interpolate_tail_samples(self):
        self.assertEqual(percentile(list(range(1, 101)), .95), 95)
        self.assertEqual(percentile([7], .99), 7)
        with self.assertRaises(ValueError):
            percentile([], .5)

    def test_closed_loop_bound_and_error_accounting(self):
        lock = threading.Lock()
        active = 0
        maximum = 0
        calls = 0
        def operation(index):
            nonlocal active, maximum, calls
            with lock:
                active += 1
                calls += 1
                maximum = max(maximum, active)
            time.sleep(.005)
            with lock:
                active -= 1
            raise HTTPError('http://localhost', 503, 'fixture', {}, None)
        result = measure(operation, .08, 4)
        self.assertEqual(result['requests'], calls)
        self.assertEqual(result['errors'], {'HTTP_503': calls})
        self.assertEqual(maximum, 4)
        self.assertGreaterEqual(result['latency_ms']['p95'], 5)
        self.assertGreater(result['requests_per_second'], 0)

    def test_invalid_workload_is_rejected(self):
        with self.assertRaises(ValueError):
            measure(lambda _: None, 0, 1)
        with self.assertRaises(ValueError):
            measure(lambda _: None, 1, 0)
