"""Benchmark a disposable local OpsPilot backend with real PostgreSQL and Keycloak.

No user-supplied URLs or databases are accepted. Credentials stay in process memory.
Results are closed-loop, synthetic, direct-backend measurements, not production SLAs.
"""
import argparse
import base64
from concurrent.futures import ThreadPoolExecutor
from contextlib import ExitStack
from datetime import datetime, timezone
import hashlib
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import math
import os
from pathlib import Path
import platform
import secrets
import socket
import subprocess
import tempfile
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid

if __package__:
    from .prepare_install import build_realm, add_first_admin
    from .provision_integration import provision
else:
    from prepare_install import build_realm, add_first_admin
    from provision_integration import provision

ROOT = Path(__file__).resolve().parents[1]


def command(*args, **kwargs):
    return subprocess.check_output(args, text=True, **kwargs).strip()


def request(url, method='GET', body=None, token=None, project=None):
    headers = {'Content-Type': 'application/json'}
    if token:
        headers['Authorization'] = 'Bearer ' + token
    if project:
        headers['X-OpsPilot-Project'] = project
    data = None if body is None else json.dumps(body).encode()
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    with urllib.request.urlopen(req, timeout=15) as response:
        data = response.read()
        return json.loads(data) if data else None


def percentile(values, fraction):
    if not values:
        raise ValueError('No samples')
    return sorted(values)[max(0, math.ceil(len(values) * fraction) - 1)]


def measure(operation, seconds, concurrency):
    """One synchronous outstanding request per worker; no target arrival rate."""
    if seconds <= 0 or concurrency < 1:
        raise ValueError('Positive duration and concurrency required')
    barrier = threading.Barrier(concurrency + 1)
    end = [0]
    def worker(index):
        samples, errors = [], {}
        barrier.wait()
        while time.perf_counter() < end[0]:
            start = time.perf_counter()
            try:
                operation(index)
            except Exception as error:
                key = 'HTTP_' + str(error.code) if isinstance(error, urllib.error.HTTPError) else type(error).__name__
                errors[key] = errors.get(key, 0) + 1
                if isinstance(error, urllib.error.HTTPError):
                    error.close()
            samples.append((time.perf_counter() - start) * 1000)
        return samples, errors
    with ThreadPoolExecutor(max_workers=concurrency) as pool:
        futures = [pool.submit(worker, index) for index in range(concurrency)]
        start = time.perf_counter()
        end[0] = start + seconds
        barrier.wait()
        results = [future.result() for future in futures]
        elapsed = time.perf_counter() - start
    samples = [value for values, _ in results for value in values]
    errors = {}
    for _, group in results:
        for key, count in group.items():
            errors[key] = errors.get(key, 0) + count
    return {'concurrency': concurrency, 'seconds': elapsed, 'requests': len(samples),
            'requests_per_second': len(samples) / elapsed, 'errors': errors,
            'latency_ms': {name: percentile(samples, fraction) for name, fraction in
                           [('p50', .5), ('p95', .95), ('p99', .99)]},
            'max_latency_ms': max(samples)}


def free_port():
    with socket.socket() as sock:
        sock.bind(('127.0.0.1', 0))
        return sock.getsockname()[1]


def wait_until(check, seconds=120):
    end = time.monotonic() + seconds
    while time.monotonic() < end:
        try:
            if check():
                return
        except (OSError, ValueError, subprocess.CalledProcessError):
            pass
        time.sleep(.25)
    raise TimeoutError('Disposable benchmark dependency did not become ready')


def run(args):
    jar = args.jar.resolve()
    report = {'schema': 1, 'kind': 'local synthetic closed-loop benchmark',
              'started_at': datetime.now(timezone.utc).isoformat(),
              'source_commit': command('git', 'rev-parse', 'HEAD', cwd=ROOT),
              'working_tree_modified': bool(command('git', 'status', '--porcelain', cwd=ROOT)),
              'jar_sha256': hashlib.sha256(jar.read_bytes()).hexdigest(),
              'harness_sha256': hashlib.sha256(Path(__file__).read_bytes()).hexdigest(),
              'backend_source_sha256': hashlib.sha256(b''.join(
                  path.relative_to(ROOT).as_posix().encode() + b'\x00' + path.read_bytes()
                  for path in sorted([ROOT / 'backend/pom.xml',
                      *(path for path in (ROOT / 'backend/src/main').rglob('*') if path.is_file())]))).hexdigest(),
              'environment': {'os': platform.platform(), 'architecture': platform.machine(),
                              'logical_cpus': os.cpu_count(), 'python': platform.python_version(),
                              'java': subprocess.run([args.java, '-version'], capture_output=True,
                                                     text=True, check=True).stderr.splitlines()[0],
                              'mem_total_kib': int(next(line.split()[1] for line in
                                  Path('/proc/meminfo').read_text().splitlines() if line.startswith('MemTotal:'))),
                              'other_running_containers': len(command('docker', 'ps', '-q').splitlines())},
              'limits': {'jvm_heap': '512 MiB', 'postgres_memory': '512 MiB',
                         'keycloak_memory': '768 MiB', 'hikari_pool': 8},
              'budgets': {'read_p95_ms': 250, 'push_p95_ms': 500, 'allowed_request_errors': 0},
              'workload': {'seed_services': 100, 'seed_incidents': 1000,
                           'duration_per_case_seconds': args.seconds, 'repeats': args.repeats,
                           'concurrency': args.concurrency, 'warmup_seconds': 3,
                           'http_connection_reuse': False},
              'cases': [], 'correctness': {}, 'resources': [],
              'exclusions': ['public network/TLS and Caddy', 'AI model inference',
                             'open-loop overload and long soak', 'multi-host capacity']}
    args.output.parent.mkdir(parents=True, exist_ok=True)
    if args.output.exists():
        raise FileExistsError('Choose a new report path')
    containers = []
    def docker(*parts, **kwargs):
        return command('docker', *parts, **kwargs)
    def start_container(*parts, **kwargs):
        container = docker('run', '--rm', '-d', '--pull=never',
                           '--label', 'opspilot.benchmark=disposable', *parts, **kwargs)
        containers.append(container)
        return container
    with ExitStack() as stack:
        stack.callback(lambda: [subprocess.run(['docker', 'rm', '-f', container],
                        stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL) for container in containers])
        directory = Path(stack.enter_context(tempfile.TemporaryDirectory(prefix='opspilot-benchmark-')))
        os.chmod(directory, 0o700)
        password = secrets.token_urlsafe(32)
        pg = start_container('--memory=512m', '-p', '127.0.0.1::5432', '-e', 'POSTGRES_PASSWORD',
                             'postgres:17', env={**os.environ, 'POSTGRES_PASSWORD': password})
        db_port = docker('port', pg, '5432/tcp').rsplit(':', 1)[1]
        realm = build_realm(json.loads((ROOT / 'infrastructure/keycloak/opspilot-realm.json').read_text()),
                            'http://localhost:8088', 'local')
        realm['accessTokenLifespan'] = 3600
        add_first_admin(realm, 'benchmark@example.org')
        realm_path = directory / 'realm.json'
        realm_path.write_text(json.dumps(realm))
        kc = start_container('--memory=768m', '-p', '127.0.0.1::8080',
             '-e', 'KC_BOOTSTRAP_ADMIN_USERNAME=benchmark', '-e', 'KC_BOOTSTRAP_ADMIN_PASSWORD',
             '-e', 'OPSPILOT_FIRST_PASSWORD',
             '-v', f'{realm_path}:/opt/keycloak/data/import/opspilot-realm.json:ro',
             'quay.io/keycloak/keycloak:26.8.3', 'start-dev', '--import-realm',
             env={**os.environ, 'KC_BOOTSTRAP_ADMIN_PASSWORD': password, 'OPSPILOT_FIRST_PASSWORD': password})
        origin = 'http://127.0.0.1:' + docker('port', kc, '8080/tcp').rsplit(':', 1)[1]
        wait_until(lambda: request(origin + '/realms/opspilot'))
        def token(realm_name, **fields):
            data = urllib.parse.urlencode(fields).encode()
            with urllib.request.urlopen(origin + '/realms/' + realm_name + '/protocol/openid-connect/token',
                                        data=data, timeout=15) as response:
                return json.load(response)['access_token']
        management = token('master', client_id='admin-cli', username='benchmark',
                           password=password, grant_type='password')
        def admin(path, method='GET', body=None):
            return request(origin + '/admin/realms/opspilot' + path, method, body, management)
        sender = provision(origin, management, 'benchmark-sender')
        def client_token(client_id):
            client = admin('/clients?clientId=' + client_id)[0]
            secret = admin('/clients/' + client['id'] + '/client-secret')['value']
            return token('opspilot', client_id=client_id, client_secret=secret,
                         grant_type='client_credentials')
        sender_token = client_token(sender['clientId'])
        operator_token = command('node', 'tests/login.mjs', cwd=ROOT / 'frontend',
            env={**os.environ, 'LOGIN_ORIGIN': origin, 'LOGIN_TEMP_PASSWORD': password,
                 'LOGIN_TOKEN_STDOUT': '1'})
        def sql(statement):
            return docker('exec', '-i', pg, 'psql', '-U', 'postgres', '-Atq',
                          '-v', 'ON_ERROR_STOP=1', input=statement)
        api_port, metrics_port = free_port(), free_port()
        api = 'http://127.0.0.1:' + str(api_port)
        env = {'PATH': os.environ['PATH'], 'SERVER_ADDRESS': '127.0.0.1', 'SERVER_PORT': str(api_port),
               'MANAGEMENT_SERVER_PORT': str(metrics_port), 'SPRING_BOOT_ADMIN_CLIENT_ENABLED': 'false',
               'SPRING_DATASOURCE_URL': 'jdbc:postgresql://127.0.0.1:' + db_port + '/postgres',
               'SPRING_DATASOURCE_USERNAME': 'postgres', 'SPRING_DATASOURCE_PASSWORD': password,
               'DB_PASSWORD': password, 'OPSPILOT_JWT_ISSUER': origin + '/realms/opspilot',
               'OPSPILOT_MONITORING_ENABLED': 'false', 'OPSPILOT_AI_ENABLED': 'false'}
        log = stack.enter_context(tempfile.TemporaryFile())
        process = subprocess.Popen([args.java, '-Xms128m', '-Xmx512m', '-jar',
                                    str(args.upgrade_from_jar.resolve() if args.upgrade_from_jar else jar)],
                                    env=env, stdout=log, stderr=subprocess.STDOUT)
        def stop():
            if process.poll() is None:
                process.terminate()
                try:
                    process.wait(timeout=40)
                except subprocess.TimeoutExpired:
                    process.kill(); process.wait()
        stack.callback(stop)
        wait_until(lambda: process.poll() is None and request('http://127.0.0.1:' + str(metrics_port) + '/actuator/health')['status'] == 'UP')
        def call(path, method='GET', body=None, credential=operator_token, project=None):
            return request(api + '/api/v1' + path, method, body, credential, project)
        workspace = call('/workspaces', 'POST', {'name': 'Synthetic benchmark'})['id']
        project = call('/workspaces/' + workspace + '/projects', 'POST', {'name': 'Benchmark'})['id']
        services = [str(uuid.uuid4()) for _ in range(100)]
        sql('\n'.join(f"INSERT INTO monitored_services(id,project_id,service_key,display_name,environment) "
                      f"VALUES ('{service}','{project}','benchmark-{i}','Synthetic service {i}','PRODUCTION');"
                      for i, service in enumerate(services)))
        sql(f"INSERT INTO incidents(id,root_service_id,title,description,severity,status,created_at,updated_at) "
            f"SELECT gen_random_uuid(),'{services[-1]}','Synthetic incident','Benchmark fixture','SEV3','OPEN',now(),now() FROM generate_series(1,1000)")
        for service in services[:max(args.concurrency) + 1]:
            path = '/services/' + service + '/monitoring'
            call(path, 'PUT', {'mode': 'PUSH', 'enabled': True, 'endpointId': None,
                              'intervalSeconds': 10, 'failureThreshold': 3, 'recoveryThreshold': 2}, project=project)
            call(path + '/grants', 'PUT', {**sender, 'granted': True}, project=project)
        if args.upgrade_from_jar:
            before = sql("SELECT (SELECT count(*) FROM monitored_services), "
                         "(SELECT count(*) FROM incidents), (SELECT count(*) FROM integration_service_grants)")
            stop()
            process = subprocess.Popen([args.java, '-Xms128m', '-Xmx512m', '-jar', str(jar)],
                                        env=env, stdout=log, stderr=subprocess.STDOUT)
            wait_until(lambda: request('http://127.0.0.1:' + str(metrics_port) + '/actuator/health')['status'] == 'UP')
            after = sql("SELECT (SELECT count(*) FROM monitored_services), "
                        "(SELECT count(*) FROM incidents), (SELECT count(*) FROM integration_service_grants)")
            assert before == after
            assert any(item['id'] == workspace for item in call('/workspaces'))
            assert call('/services?size=20', project=project)['totalElements'] == 100
            report['correctness']['preview_upgrade_records_and_identity'] = {
                'status': 'passed', 'counts_before': before, 'counts_after': after,
                'old_jar_sha256': hashlib.sha256(args.upgrade_from_jar.read_bytes()).hexdigest()}
        def event(service, outcome='SUCCESS', event_id=None):
            return call('/integrations/services/' + service + '/events', 'POST',
                 {'eventId': event_id or str(uuid.uuid4()), 'checkedAt': datetime.now(timezone.utc).isoformat(),
                  'outcome': outcome, 'httpStatus': 200 if outcome == 'SUCCESS' else 503, 'latencyMs': 1},
                 credential=sender_token)
        special = services[max(args.concurrency)]
        # Real concurrent retries of one event, followed by threshold transitions.
        event_id = str(uuid.uuid4())
        with ThreadPoolExecutor(max_workers=8) as pool:
            receipts = list(pool.map(lambda _: event(special, event_id=event_id), range(32)))
        assert sum(not item['duplicate'] for item in receipts) == 1, 'Deduplication failed'
        for _ in range(3): event(special, 'HTTP_ERROR')
        assert sql(f"SELECT health_status FROM service_health_monitors WHERE service_id='{special}'") == 'DOWN'
        for _ in range(2): event(special)
        assert sql(f"SELECT health_status FROM service_health_monitors WHERE service_id='{special}'") == 'UP'
        assert sql(f"SELECT count(*) FROM incidents WHERE root_service_id='{special}'") == '1'
        assert sql(f"SELECT total_checks FROM service_health_monitors WHERE service_id='{special}'") == '6'
        report['correctness'].update({'32_concurrent_retries_one_event': 'passed',
                    'failure_3_recovery_2_single_incident': 'passed'})
        for name, credential, target_project in [('anonymous', None, project),
                                                  ('wrong_project', operator_token, str(uuid.uuid4()))]:
            try:
                call('/services', credential=credential, project=target_project)
                raise AssertionError('Access boundary failed')
            except urllib.error.HTTPError as error:
                assert error.code in (401, 403, 404), error.code
                error.close()
                report['correctness'][name] = 'passed'
        cycles = [0] * max(args.concurrency)
        def outage_cycle(index):
            outcome = 'HTTP_ERROR' if cycles[index] % 5 < 3 else 'SUCCESS'
            cycles[index] += 1
            return event(services[index], outcome)
        operations = {
            'read_services': lambda index: call('/services?size=20', project=project),
            'read_incidents': lambda index: call('/incidents?size=20', project=project),
            'push_unique_events': lambda index: event(services[index]),
            'push_outage_recovery_cycles': outage_cycle}
        def resources():
            stats = Path('/proc/' + str(process.pid) + '/stat').read_text().split()
            rss = int(next(line.split()[1] for line in Path('/proc/' + str(process.pid) + '/status').read_text().splitlines()
                           if line.startswith('VmRSS:')))
            containers_stats = [json.loads(line) for line in docker('stats', '--no-stream', '--format', '{{json .}}', pg, kc).splitlines()]
            return {'process_cpu_seconds': (int(stats[13]) + int(stats[14])) / os.sysconf('SC_CLK_TCK'),
                    'process_rss_kib': rss, 'sample_time': time.perf_counter(), 'container_samples': [
                        {key: value for key, value in item.items() if key in ['CPUPerc','MemUsage','MemPerc']}
                        for item in containers_stats]}
        for name, operation in operations.items():
            measure(operation, 3, 1)
            for concurrency in args.concurrency:
                for repeat in range(args.repeats):
                    before = resources()
                    result = measure(operation, args.seconds, concurrency)
                    after = resources()
                    result.update({'name': name, 'repeat': repeat + 1,
                                   'backend_cpu_core_percent': 100 * (after['process_cpu_seconds'] - before['process_cpu_seconds']) / (after['sample_time'] - before['sample_time']),
                                   'backend_rss_kib_after': after['process_rss_kib']})
                    report['cases'].append(result)
                    report['resources'].append(after)
                    print(json.dumps(result), flush=True)
        # Measure the existing deployment-controlled scheduler without weakening
        # the approved-public-endpoint SSRF checks. Only this owned loopback stub is polled.
        class Stub(BaseHTTPRequestHandler):
            def do_GET(self):
                with phase['lock']:
                    phase['active'] += 1
                    phase['maximum'] = max(phase['maximum'], phase['active'])
                    phase['first'] = phase['first'] or time.perf_counter()
                time.sleep(.1)
                self.send_response(200)
                self.send_header('Content-Length', '0')
                self.end_headers()
                with phase['lock']:
                    phase['active'] -= 1
                    phase['finished'] += 1
                    phase['last'] = time.perf_counter()
            def log_message(self, *args):
                pass
        stub = ThreadingHTTPServer(('127.0.0.1', 0), Stub)
        thread = threading.Thread(target=stub.serve_forever, daemon=True)
        thread.start()
        stack.callback(stub.server_close)
        stack.callback(stub.shutdown)
        static_services = services[40:56]
        ids = ','.join("'" + value + "'" for value in static_services)
        report['scheduler'] = []
        for parallelism in (1, 4):
            for repeat in range(2):
                stop()
                phase = {'lock': threading.Lock(), 'active': 0, 'maximum': 0,
                         'first': None, 'last': None, 'finished': 0}
                before_checks = int(sql(f"SELECT coalesce(sum(total_checks),0) FROM service_health_monitors WHERE service_id IN ({ids})"))
                settings = {'opspilot': {'monitoring': {'enabled': True,
                    'parallelism': parallelism, 'interval-ms': 600000,
                    'targets': [{'serviceId': service, 'url': 'http://127.0.0.1:' + str(stub.server_port)}
                                for service in static_services]}}}
                process = subprocess.Popen([args.java, '-Xms128m', '-Xmx512m', '-jar', str(jar)],
                    env={**env, 'SPRING_APPLICATION_JSON': json.dumps(settings)},
                    stdout=log, stderr=subprocess.STDOUT)
                wait_until(lambda: phase['finished'] == len(static_services))
                wait_until(lambda: int(sql(f"SELECT coalesce(sum(total_checks),0) FROM service_health_monitors WHERE service_id IN ({ids})"))
                           == before_checks + len(static_services))
                assert phase['maximum'] <= parallelism
                if parallelism > 1:
                    assert phase['maximum'] > 1, 'Scheduler did not run concurrent probes'
                report['scheduler'].append({'path': 'deployment-controlled targets',
                    'parallelism': parallelism, 'repeat': repeat + 1, 'targets': len(static_services),
                    'stub_delay_ms': 100, 'observed_max_in_flight': phase['maximum'],
                    'probe_round_seconds': phase['last'] - phase['first'],
                    'all_observations_persisted': True})
        report['correctness']['recorded_events_match_successful_pushes'] = 'passed' if all(
            not result['errors'] for result in report['cases']) else 'failed'
        # Include warmups in the database/accounting comparison.
        counts = sql("SELECT (SELECT count(*) FROM integration_health_events), "
                     f"(SELECT sum(total_checks) FROM service_health_monitors WHERE service_id NOT IN ({ids}))").split('|')
        assert counts[0] == counts[1], 'Push event and monitor accounting differ'
        report['correctness']['event_monitor_accounting'] = {'events': int(counts[0]), 'checks': int(counts[1])}
        report['status'] = 'passed' if all(not item['errors'] and item['latency_ms']['p95'] <=
            (250 if item['name'].startswith('read_') else 500) for item in report['cases']) else 'failed'
        report['finished_at'] = datetime.now(timezone.utc).isoformat()
        args.output.write_text(json.dumps(report, indent=2) + '\n')
    if report['status'] != 'passed':
        raise RuntimeError('Benchmark observed request errors; inspect the report')
    return report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--jar', type=Path, required=True)
    parser.add_argument('--java', default='java')
    parser.add_argument('--upgrade-from-jar', type=Path)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--seconds', type=float, default=10)
    parser.add_argument('--repeats', type=int, default=3)
    parser.add_argument('--concurrency', type=int, nargs='+', default=[1, 4, 8])
    args = parser.parse_args()
    if args.seconds <= 0 or args.repeats < 1 or any(value < 1 or value > 32 for value in args.concurrency):
        parser.error('Positive duration/repeats and concurrency from 1 to 32 required')
    run(args)


if __name__ == '__main__':
    main()
