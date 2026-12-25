package com.opspilot.shared.security;

import io.micrometer.core.instrument.MeterRegistry;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.concurrent.Semaphore;
import java.util.function.Supplier;

@Component
public class InvestigationGuard {

    private final Semaphore concurrentRequests;

    private final MeterRegistry registry;

    private final int capacity;

    private final double refillPerNano;

    private double tokens;

    private long lastRefill;

    public InvestigationGuard(

            @Value("${opspilot.security.ai-burst-capacity:5}")
            int capacity,

            @Value("${opspilot.security.ai-requests-per-minute:5}")
            int requestsPerMinute,

            @Value("${opspilot.security.ai-max-concurrent:2}")
            int maxConcurrent,

            MeterRegistry registry
    ) {

        if (capacity < 1
                || requestsPerMinute < 1
                || maxConcurrent < 1) {

            throw new IllegalArgumentException(
                    "Invalid AI investigation limits"
            );
        }

        this.capacity = capacity;

        this.tokens = capacity;

        this.refillPerNano =
                requestsPerMinute / 60_000_000_000.0;

        this.lastRefill = System.nanoTime();

        this.concurrentRequests =
                new Semaphore(maxConcurrent);

        this.registry = registry;
    }

    public <T> T execute(Supplier<T> operation) {

        if (!concurrentRequests.tryAcquire()) {

            reject("concurrency");

            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Too many concurrent investigations"
            );
        }

        try {

            if (!consumeToken()) {

                reject("rate");

                throw new ResponseStatusException(
                        HttpStatus.TOO_MANY_REQUESTS,
                        "Investigation rate limit exceeded"
                );
            }

            registry.counter(
                    "opspilot.investigation.accepted"
            ).increment();

            return operation.get();

        } finally {

            concurrentRequests.release();
        }
    }

    private synchronized boolean consumeToken() {

        long now = System.nanoTime();

        long elapsed = now - lastRefill;

        tokens = Math.min(
                capacity,
                tokens + elapsed * refillPerNano
        );

        lastRefill = now;

        if (tokens < 1.0) {
            return false;
        }

        tokens -= 1.0;

        return true;
    }

    private void reject(String reason) {

        registry.counter(
                "opspilot.investigation.rejected",
                "reason", reason
        ).increment();
    }
}