package com.opspilot.monitoring.domain;

import java.time.Instant;
import java.util.Objects;

public record HealthObservation(

        Instant checkedAt,

        Outcome outcome,

        Integer httpStatus,

        long latencyMs

) {

    public HealthObservation {

        Objects.requireNonNull(checkedAt);
        Objects.requireNonNull(outcome);

        if (latencyMs < 0) {
            throw new IllegalArgumentException(
                    "Latency cannot be negative"
            );
        }
    }

    public boolean healthy() {
        return outcome == Outcome.SUCCESS;
    }

    public enum Outcome {

        SUCCESS,

        HTTP_ERROR,

        TIMEOUT,

        IO_ERROR
    }
}