package com.opspilot.monitoring.infrastructure;

import com.opspilot.monitoring.domain.HealthObservation;
import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.SystemDefaultDnsResolver;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.io.CloseMode;
import org.apache.hc.core5.util.Timeout;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ScheduledThreadPoolExecutor;

import static com.opspilot.monitoring.domain.HealthObservation.Outcome.*;

public class HttpHealthProbe implements AutoCloseable {

    private final CloseableHttpClient client;
    private final Duration timeout;
    private final ScheduledThreadPoolExecutor deadlines = new ScheduledThreadPoolExecutor(1);

    public HttpHealthProbe(Duration connectTimeout, Duration requestTimeout) {
        this(connectTimeout, requestTimeout, new HealthEndpoint());
    }

    HttpHealthProbe(Duration connectTimeout, Duration requestTimeout, DnsResolver resolver) {
        timeout = requestTimeout;
        deadlines.setRemoveOnCancelPolicy(true);
        var connections = PoolingHttpClientConnectionManagerBuilder.create()
                .setDnsResolver(resolver)
                .setDefaultConnectionConfig(ConnectionConfig.custom()
                        .setConnectTimeout(Timeout.of(connectTimeout))
                        .setSocketTimeout(Timeout.of(requestTimeout))
                        .build())
                .build();

        client = HttpClients.custom()
                .setConnectionManager(connections)
                .setDefaultRequestConfig(RequestConfig.custom()
                        .setConnectionRequestTimeout(Timeout.of(connectTimeout))
                        .setResponseTimeout(Timeout.of(requestTimeout))
                        .build())
                .disableAutomaticRetries()
                .disableCookieManagement()
                .disableRedirectHandling()
                .disableContentCompression()
                .build();
    }

    // Only deployment-controlled YAML targets may use the private network.
    public static HttpHealthProbe forStaticTargets(Duration connect, Duration request) {
        return new HttpHealthProbe(connect, request, SystemDefaultDnsResolver.INSTANCE);
    }

    public HealthObservation check(URI endpoint) {
        Instant checkedAt = Instant.now();
        long started = System.nanoTime();
        var request = new HttpGet(endpoint);
        var deadline = deadlines.schedule(() -> request.cancel(), timeout.toMillis(), TimeUnit.MILLISECONDS);
        try (var response = client.executeOpen(null, request, null)) {
            int status = response.getCode();
            // Abort before closing so an unlimited body cannot tie up a worker.
            request.cancel();
            return new HealthObservation(checkedAt, status >= 200 && status < 300
                    ? SUCCESS : HTTP_ERROR, status, elapsedMillis(started));
        } catch (SocketTimeoutException exception) {
            return new HealthObservation(checkedAt, TIMEOUT, null, elapsedMillis(started));
        } catch (IOException exception) {
            return new HealthObservation(checkedAt, deadline.isDone() ? TIMEOUT : IO_ERROR, null, elapsedMillis(started));
        } finally {
            deadline.cancel(false);
        }
    }

    private long elapsedMillis(long started) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
    }

    @Override
    public void close() {
        deadlines.shutdownNow();
        client.close(CloseMode.IMMEDIATE);
    }
}
