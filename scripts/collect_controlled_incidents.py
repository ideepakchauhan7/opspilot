"""Collect real observations from owned loopback fault fixtures, with separate labels."""
import argparse
from concurrent.futures import ThreadPoolExecutor, TimeoutError
from contextlib import ExitStack
from datetime import datetime, timezone
import hashlib
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
from pathlib import Path
import socket
import ssl
import subprocess
import tempfile
import threading
import time
import urllib.error
import urllib.request
import uuid


def collect(output, repeats=10):
    if output.exists():
        raise FileExistsError('Choose a fresh dataset path')
    state = {'upstream': True}
    class Endpoint(BaseHTTPRequestHandler):
        def do_GET(self):
            self.send_response(200 if state['upstream'] else 503)
            self.end_headers()
            self.wfile.write(b'fixture')
        def log_message(self, *args): pass
    with ExitStack() as stack:
        temporary = Path(stack.enter_context(tempfile.TemporaryDirectory(prefix='opspilot-faults-')))
        key, cert = temporary / 'key.pem', temporary / 'cert.pem'
        subprocess.run(['openssl', 'req', '-x509', '-newkey', 'rsa:2048', '-nodes',
            '-keyout', str(key), '-out', str(cert), '-days', '1', '-subj', '/CN=localhost',
            '-addext', 'subjectAltName=DNS:localhost'], check=True, capture_output=True)
        def server(tls=False):
            http = ThreadingHTTPServer(('127.0.0.1', 0), Endpoint)
            if tls:
                context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
                context.load_cert_chain(cert, key)
                http.socket = context.wrap_socket(http.socket, server_side=True)
            threading.Thread(target=http.serve_forever, daemon=True).start()
            stack.callback(http.server_close)
            stack.callback(http.shutdown)
            return http
        upstream, secure = server(), server(True)
        pool = stack.enter_context(ThreadPoolExecutor(max_workers=2))
        healthy_tls = ssl.create_default_context(cafile=str(cert))
        gate = threading.Event()
        def probe(kind, broken):
            start = time.perf_counter()
            try:
                if kind == 'DNS_CONFIGURATION':
                    host = 'unconfigured-fixture.invalid' if broken else 'localhost'
                    socket.getaddrinfo(host, upstream.server_port)
                    with urllib.request.urlopen('http://localhost:' + str(upstream.server_port), timeout=2) as response:
                        status = response.status
                elif kind == 'TLS_TRUST_FAILURE':
                    context = ssl.create_default_context() if broken else healthy_tls
                    with urllib.request.urlopen('https://localhost:' + str(secure.server_port), context=context, timeout=2) as response:
                        status = response.status
                elif kind == 'UPSTREAM_UNAVAILABLE':
                    with urllib.request.urlopen('http://localhost:' + str(upstream.server_port), timeout=2) as response:
                        status = response.status
                elif kind == 'BAD_DEPLOYMENT':
                    revision = 2 if broken else 1
                    value = 100 / (0 if revision == 2 else 10)
                    status = 200 if value == 10 else 500
                else:
                    job = pool.submit(lambda: 200)
                    try: status = job.result(timeout=.2)
                    except TimeoutError:
                        job.cancel()
                        raise TimeoutError('thread pool active=2 capacity=2; task queued; waiting for available worker exceeded 200 ms')
                return {'status': status, 'outcome': 'SUCCESS', 'error': '',
                        'latency_ms': (time.perf_counter() - start) * 1000}
            except Exception as error:
                if isinstance(error, urllib.error.HTTPError):
                    status, outcome = error.code, 'HTTP_ERROR'
                    error.close()
                else:
                    status = None
                    outcome = 'TIMEOUT' if isinstance(error, TimeoutError) else 'IO_ERROR'
                text = type(error).__name__ + ': ' + str(error)
                if kind == 'UPSTREAM_UNAVAILABLE': text = 'Upstream HTTP request failed: ' + text
                if kind == 'BAD_DEPLOYMENT': text = 'Observed application revision=2: ' + text
                return {'status': status, 'outcome': outcome, 'error': text[:300],
                        'latency_ms': (time.perf_counter() - start) * 1000}
        causes = ['DNS_CONFIGURATION', 'TLS_TRUST_FAILURE', 'UPSTREAM_UNAVAILABLE',
                  'BAD_DEPLOYMENT', 'THREAD_POOL_EXHAUSTION']
        cases = []
        for repetition in range(repeats):
            for cause in causes:
                before = probe(cause, False)
                assert before['outcome'] == 'SUCCESS'
                holds = []
                try:
                    if cause == 'UPSTREAM_UNAVAILABLE': state['upstream'] = False
                    if cause == 'THREAD_POOL_EXHAUSTION':
                        gate.clear()
                        barrier = threading.Barrier(3)
                        def hold(): barrier.wait(); gate.wait(timeout=5)
                        holds = [pool.submit(hold) for _ in range(2)]
                        barrier.wait(timeout=3)
                    fault = probe(cause, True)
                    assert fault['outcome'] != 'SUCCESS', (cause, fault)
                finally:
                    state['upstream'] = True
                    gate.set()
                    for job in holds: job.result(timeout=6)
                after = probe(cause, False)
                assert after['outcome'] == 'SUCCESS', (cause, after)
                number = len(cases) + 1
                context = {'incidentId': str(uuid.uuid4()), 'evidence': [
                    {'id': 'E1', 'kind': 'INCIDENT', 'text':
                        f'Root service=fixture-{number}; severity=SEV2; status=OPEN. Description=' + fault['error']},
                    {'id': 'E2', 'kind': 'HEALTH', 'text':
                        f"Latest observation: status=DOWN; outcome={fault['outcome']}; HTTP={fault['status']}; latencyMs={fault['latency_ms']:.1f}."}]}
                cases.append({'id': f'controlled-{number:02}', 'expected_category': cause,
                              'fault_family_repetition': repetition + 1,
                              'proof': {'baseline': before, 'fault': fault, 'restored': after}, 'context': context})
        data = {'scope': f'{len(cases)} controlled local fault episodes, five fixture families repeated {repeats} times; not independent real production incidents',
                'evidence_mode': 'captured diagnostic errors in incident-description evidence; equivalent to include-free-text=true, not default context',
                'collector_sha256': hashlib.sha256(Path(__file__).read_bytes()).hexdigest(),
                'collected_at': datetime.now(timezone.utc).isoformat(),
                'causal_checks': 'each case succeeds before injection, fails during the owned intervention, succeeds after restoration; labels withheld from model',
                'cases': cases}
        output.parent.mkdir(parents=True, exist_ok=True)
        output.write_text(json.dumps(data, indent=2) + '\n')
        print('Collected', len(cases), 'verified controlled fault episodes:', output)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--repeats', type=int, default=10)
    args = parser.parse_args()
    if args.repeats < 1: parser.error('Positive repeat count required')
    collect(args.output, args.repeats)
