package com.opspilot.benchmark;

import com.opspilot.registry.application.RegistryService;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
@DirtiesContext
@EnabledIfSystemProperty(named = "opspilot.evaluate", matches = "true")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "opspilot.monitoring.enabled=true", "opspilot.monitoring.parallelism=4",
        "opspilot.monitoring.interval-ms=500", "opspilot.monitoring.poll-ms=500",
        "opspilot.monitoring.failure-threshold=3", "opspilot.monitoring.recovery-threshold=2",
        "spring.boot.admin.client.enabled=false"})
class MonitoringImpactBenchmarkTest {
    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17");
    static final UUID project = UUID.randomUUID();
    static final List<UUID> services = java.util.stream.IntStream.range(0, 100)
            .mapToObj(i -> UUID.nameUUIDFromBytes(("evaluation-service-" + i).getBytes())).toList();
    static final AtomicReference<String> failed = new AtomicReference<>("");
    static final AtomicLong probes = new AtomicLong();
    static final HttpServer stub = startStub();

    static HttpServer startStub() {
        try {
            var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
            server.createContext("/", exchange -> {
                try { Thread.sleep(50); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                probes.incrementAndGet();
                int status = exchange.getRequestURI().getPath().equals("/" + failed.get()) ? 503 : 200;
                exchange.sendResponseHeaders(status, -1);
                exchange.close();
            });
            server.start();
            return server;
        } catch (Exception error) { throw new IllegalStateException(error); }
    }

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", postgres::getJdbcUrl);
        properties.add("spring.datasource.username", postgres::getUsername);
        properties.add("spring.datasource.password", postgres::getPassword);
        for (int i = 0; i < 16; i++) {
            final int index = i;
            properties.add("opspilot.monitoring.targets[" + i + "].service-id", () -> services.get(index).toString());
            properties.add("opspilot.monitoring.targets[" + i + "].url",
                    () -> "http://127.0.0.1:" + stub.getAddress().getPort() + "/" + services.get(index));
        }
    }

    @Autowired JdbcClient jdbc;
    @Autowired RegistryService registry;

    long count(String sql, Object... parameters) {
        return jdbc.sql(sql).params(parameters).query(Long.class).single();
    }

    void waitFor(java.util.function.BooleanSupplier condition, int seconds) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(seconds).toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() >= deadline) throw new AssertionError("Timed out waiting for persisted state");
            Thread.sleep(25);
        }
    }

    @Test
    void evaluateScheduledDetectionAndGraphRecall() throws Exception {
        try {
            UUID workspace = UUID.randomUUID();
            jdbc.sql("INSERT INTO workspaces(id,name) VALUES (?, 'Synthetic evaluation')").param(workspace).update();
            jdbc.sql("INSERT INTO projects(id,workspace_id,name) VALUES (?,?,'Evaluation')").params(project, workspace).update();
            for (int i = 0; i < services.size(); i++) {
                jdbc.sql("INSERT INTO monitored_services(id,project_id,service_key,display_name,environment) VALUES (?,?,?,?,'PRODUCTION')")
                        .params(services.get(i), project, "evaluation-" + i, "Synthetic service " + i).update();
            }
            // Five independent components with chains, fanout and reconverging paths.
            // Edges mean hard dependencies in this simulation, not observed production failure propagation.
            Set<String> edges = new LinkedHashSet<>();
            for (int i = 0; i < 100; i++) if (i % 20 != 0) edges.add(i + ":" + (i - 1));
            Random random = new Random(3801);
            while (edges.size() < 250) {
                int consumer = random.nextInt(100), provider = random.nextInt(100);
                if (consumer / 20 == provider / 20 && provider < consumer) edges.add(consumer + ":" + provider);
            }
            Map<Integer, Set<Integer>> consumers = new HashMap<>();
            for (String edge : edges) {
                String[] pair = edge.split(":");
                int consumer = Integer.parseInt(pair[0]), provider = Integer.parseInt(pair[1]);
                registry.connect(services.get(consumer), services.get(provider));
                consumers.computeIfAbsent(provider, ignored -> new HashSet<>()).add(consumer);
            }
            long truePositives = 0, falseNegatives = 0, falsePositives = 0;
            int emptyTruth = 0;
            for (int scenario = 0; scenario < 200; scenario++) {
                int root = scenario % services.size();
                Set<Integer> expectedIndices = new HashSet<>();
                ArrayDeque<Integer> queue = new ArrayDeque<>(consumers.getOrDefault(root, Set.of()));
                while (!queue.isEmpty()) {
                    int next = queue.removeFirst();
                    if (expectedIndices.add(next)) queue.addAll(consumers.getOrDefault(next, Set.of()));
                }
                Set<UUID> expected = new HashSet<>();
                expectedIndices.forEach(index -> expected.add(services.get(index)));
                var actual = registry.analyzeImpact(services.get(root)).impactedServices().stream()
                        .map(item -> item.id()).collect(java.util.stream.Collectors.toSet());
                truePositives += actual.stream().filter(expected::contains).count();
                falseNegatives += expected.stream().filter(id -> !actual.contains(id)).count();
                falsePositives += actual.stream().filter(id -> !expected.contains(id)).count();
                if (expected.isEmpty()) emptyTruth++;
                assertThat(actual).containsExactlyInAnyOrderElementsOf(expected);
            }
            waitFor(() -> count("SELECT count(*) FROM service_health_monitors WHERE health_status='UP'") == 16, 30);
            long firstCount = probes.get(), start = System.nanoTime();
            List<Double> latencies = new ArrayList<>();
            Random jitter = new Random(3802);
            for (int trial = 0; trial < 40; trial++) {
                UUID root = services.get(trial % 16);
                waitFor(() -> count("SELECT count(*) FROM service_health_monitors WHERE service_id=? AND health_status='UP'", root) == 1, 15);
                long before = count("SELECT count(*) FROM incidents WHERE root_service_id=?", root);
                Thread.sleep(jitter.nextInt(500));
                long onset = System.nanoTime();
                failed.set(root.toString());
                waitFor(() -> count("SELECT count(*) FROM incidents WHERE root_service_id=?", root) > before, 15);
                latencies.add((System.nanoTime() - onset) / 1_000_000_000.0);
                failed.set("");
                waitFor(() -> count("SELECT count(*) FROM service_health_monitors WHERE service_id=? AND health_status='UP'", root) == 1, 15);
            }
            double elapsed = (System.nanoTime() - start) / 1_000_000_000.0;
            long completedProbes = probes.get() - firstCount;
            var sorted = latencies.stream().sorted().toList();
            double p95 = sorted.get((int)Math.ceil(.95 * sorted.size()) - 1);
            String json = """
                {"scope":"local synthetic scheduled legacy targets and hard-dependency graph simulation",
                 "services_monitored":16,"workers":4,"round_delay_ms":500,"endpoint_delay_ms":50,
                 "failure_threshold":3,"recovery_threshold":2,"duration_seconds":%s,
                 "completed_checks":%s,"checks_per_second":%s,"incident_trials":40,
                 "p95_incident_detection_seconds":%s,"observer_poll_ms":25,"detection_seconds":%s,
                 "graph_services":100,"graph_edges":250,"simulated_failures":200,
                 "true_positives":%s,"false_negatives":%s,"false_positives":%s,
                 "empty_expected_sets":%s,"micro_impact_recall":%s,
                 "limitations":["local shared host","synthetic hard-dependency assumption",
                 "potential impact does not prove actual downstream outage","not public DNS/TLS or database-policy polling throughput"]}
                """.formatted(elapsed, completedProbes, completedProbes / elapsed, p95, latencies,
                        truePositives, falseNegatives, falsePositives, emptyTruth,
                        (double)truePositives / (truePositives + falseNegatives));
            Path output = Path.of(System.getProperty("opspilot.evaluation.output", "target/monitoring-impact-evaluation.json"));
            Files.createDirectories(output.toAbsolutePath().getParent());
            Files.writeString(output, json);
            System.out.println("EVALUATION_REPORT=" + output.toAbsolutePath());
        } finally {
            failed.set("");
            stub.stop(0);
        }
    }
}
