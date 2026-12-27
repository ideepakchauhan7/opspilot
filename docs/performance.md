# Performance benchmarks and v1.0 verification

## Scope

The reference benchmark is a local synthetic, closed-loop test of the executable Java backend, real PostgreSQL 17 and Keycloak 26.8.3. It exercises production authentication and business modules using generated test identities and isolated databases. The public Amplify site hosts product information and is not the application benchmark target.

The machine also runs other applications. Results cannot establish production capacity, an SLA, maximum throughput or minimum hardware requirements. No requests are sent to a public customer's application or health endpoint.

## Workload and methodology

The fixture starts with 100 services and 1,000 incidents in a synthetic project with no dependency edges. Large dependency graphs are not performance-tested here. It signs into the actual dashboard client using authorization code flow with PKCE and completes the mandatory first password change. A separate client-credentials sender receives explicit grants. Authentication is never disabled. The disposable realm uses one-hour access tokens so repeated cases can finish; token-issuance throughput is not measured.

Four operations are measured: paginated service reads, paginated incident reads, successful unique push events, and repeated three-failure/two-success push cycles. Each operation has a three-second single-worker warmup. Each measured case lasts five seconds with concurrency 1, 4 and 8, repeated three times. A worker starts its next request after the previous response, so this is a closed-loop test. It cannot describe response time under a fixed external arrival rate or overload. Each HTTP request opens its own connection. Keycloak token acquisition is outside the measured window, while backend JWT validation and authorization remain inside it.

Latency uses the client's monotonic clock and includes HTTP, application and database time. p50, p95 and p99 use nearest rank without interpolation. Errors are counted and their latency remains in the sample. Throughput divides completed attempts by actual wall time, including completion of the last in-flight requests. Repeated cases run sequentially and share an evolving database. Outage cycles add incidents. Short warmups and windows leave JIT, cache and scheduling effects visible.

The backend uses Java 21, a 128 MiB initial/512 MiB maximum heap and the default eight-connection Hikari pool. The fixture limits PostgreSQL to 512 MiB and Keycloak to 768 MiB. Host CPU is not reserved or capped. Java CPU is sampled from procfs, with 100 percent meaning one logical core; its sampling interval includes resource-sampling overhead. Reported RSS is an after-case sample, not peak heap or peak process memory. Docker CPU and memory snapshots are included separately. The load generator shares this host and can itself become a bottleneck.

The local smoke budgets are p95 <=250 ms for reads, p95 <=500 ms for push operations and zero request errors in every case. These conservative release checks were chosen before the final matrix. Passing them is not a performance guarantee on another machine.

## Correctness under concurrency and restart

The benchmark sends 32 concurrent retries of the same event and requires exactly one nonduplicate receipt. It checks that three failures mark the service down and create one incident, and that two successes recover health without automatically resolving the incident. It also checks anonymous and wrong-project access denial and matches push-event rows to recorded monitor counts.

The upgrade exercise starts the actual published v0.1.0-preview.3 JAR, creates a workspace/project, service/incident records and integration grants, then starts the v1.0 candidate against the same isolated database. It verifies record counts, project access and continued push authorization. This does not replace an operator's backup or test every historical/customized installation.

A PostgreSQL integration test uses the actual PolicyRepository to claim 24 due policies across eight workers. It rejects duplicate leases and stale completion after a policy replacement. The scheduler timing experiment separately uses 16 deployment-controlled loopback targets with a 100 ms response delay, at worker counts 1 and 4, twice each. It records observed concurrent requests and requires every observation to persist. Approved public endpoint SSRF restrictions remain unchanged. These two checks cover different paths; loopback timing is not an end-to-end benchmark of public DNS, TLS or multi-instance scheduling.

## Reproduce

From a source checkout, install the documented Java 21, Python 3, Docker and browser-test prerequisites. Pull postgres:17 and quay.io/keycloak/keycloak:26.8.3. Set NODE_PATH and CHROME_PATH if Playwright and Chrome are outside the frontend directory. Existing installations may remain running but must be listed as shared-host interference.

```sh
JAVA_HOME=/path/to/java21 mvn -B -ntp -f backend/pom.xml clean verify
python3 scripts/benchmark.py --jar backend/target/opspilot-api-1.0.0.jar --java /path/to/java21/bin/java --output /tmp/opspilot-reference.json --seconds 5 --repeats 3 --concurrency 1 4 8
```

For the upgrade check, build the previously published tag in a separate checkout and add --upgrade-from-jar with its JAR path. Without that argument, the benchmark can run but cannot satisfy the stable release evidence gate. Use a fresh output filename. The harness accepts no external application or database URLs. It creates random loopback ports and generated credentials and cleans up its own process and containers, including on interruption. It leaves existing application containers, credentials and volumes alone.

## Results and evidence

Measured reference results are recorded in benchmarks/local-reference.json in the source repository and release bundle. The source and harness hashes bind those observations to the measured implementation. Source commit and dirty-tree status describe the development checkout at measurement time. The candidate was measured before its release commit existed, so content hashes identify the backend precisely. A later documentation or version-tag commit is not presented as the measured commit.

The stable release gate checks the full matrix, local budgets, correctness, upgrade and scheduler evidence, and rejects stale backend/harness hashes. It does not make the local report a substitute for production qualification or a third-party performance certification.

AI model inference, Caddy/public TLS, internet latency, long-running soak, fixed-rate overload, other CPU architectures and restored real production identity databases remain outside these benchmarks.

The [raw reference report](https://raw.githubusercontent.com/ideepakchauhan7/opspilot/main/benchmarks/local-reference.json) is published with the source. Its JSON contains individual case results and resource snapshots so readers can inspect variation rather than relying on one headline number.

## Observed local reference results

The reference run completed 215,914 measured requests across 36 cases with zero observed request errors. The largest case p95 was 12.41 ms. The host reported 16 logical CPUs, 15.39 GiB RAM and 16 pre-existing running containers. Its Java runtime was openjdk version "21.0.11-ea" 2026-04-21. These observations apply only to the scoped fixture.

| Operation | Workers | Median requests/s | Range across repeats | Worst case p95 ms | Worst case p99 ms |
| --- | ---: | ---: | ---: | ---: | ---: |
| read_services | 1 | 476.8 | 393.2–492.9 | 5.87 | 8.99 |
| read_services | 4 | 1907.4 | 1846.1–2028.9 | 3.51 | 5.43 |
| read_services | 8 | 1872.5 | 1691.4–1950.8 | 10.01 | 14.61 |
| read_incidents | 1 | 255.1 | 198.4–299.9 | 8.12 | 9.25 |
| read_incidents | 4 | 1593.2 | 1567.7–1651.9 | 4.48 | 6.77 |
| read_incidents | 8 | 1740.6 | 1646.8–1840.3 | 8.91 | 13.41 |
| push_unique_events | 1 | 251.6 | 233.3–334.5 | 7.89 | 9.02 |
| push_unique_events | 4 | 1476.4 | 1449.0–1566.4 | 5.55 | 9.53 |
| push_unique_events | 8 | 1335.4 | 1331.2–1426.1 | 12.41 | 16.83 |
| push_outage_recovery_cycles | 1 | 256.3 | 218.2–277.7 | 9.00 | 11.25 |
| push_outage_recovery_cycles | 4 | 1550.2 | 1480.4–1558.4 | 4.54 | 7.77 |
| push_outage_recovery_cycles | 8 | 1648.1 | 1534.7–1773.7 | 10.43 | 14.75 |

The largest after-case Java RSS sample was 571.0 MiB. This includes native/JVM overhead and is not peak heap or a recommended memory allocation. CPU and container snapshots are in the raw report.

The scheduler persisted all 16 observations in each of four rounds. Probe spans were 2.032 and 1.967 seconds with one worker, and 0.587 and 0.547 seconds with four. The database claim/fencing integration test passed independently. The preview upgrade retained 100 services, 1,000 incidents and nine grants before load generation, with workspace access intact. Final push event and monitor accounting matched at 100,088 each, including warmups and correctness checks.

All chosen smoke budgets passed without runtime-engine tuning. The observed throughput variation is not evidence of a specific bottleneck. Profiling and a controlled environment would be needed before attributing it to application code, the client or shared host scheduling.

The reference host CPU identifies as 12th Gen Intel(R) Core(TM) i5-12600K. The CPU model was read from procfs on the measurement host; logical CPU and memory counts are also recorded in the raw report.
