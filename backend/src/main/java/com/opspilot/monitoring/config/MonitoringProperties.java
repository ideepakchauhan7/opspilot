package com.opspilot.monitoring.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@ConfigurationProperties(prefix = "opspilot.monitoring")
public record MonitoringProperties(

        boolean enabled,

        @DefaultValue("3")
        int failureThreshold,

        @DefaultValue("2")
        int recoveryThreshold,

        @DefaultValue("4")
        int parallelism,

        @DefaultValue("2s")
        Duration connectTimeout,

        @DefaultValue("4s")
        Duration requestTimeout,

        List<Target> targets

) {

    public MonitoringProperties {

        targets = targets == null
                ? List.of()
                : List.copyOf(targets);

        if (parallelism < 1 || parallelism > 16) {
            throw new IllegalArgumentException(
                    "Invalid monitoring parallelism"
            );
        }

        if (failureThreshold < 1
                || failureThreshold > 20
                || recoveryThreshold < 1
                || recoveryThreshold > 20) {

            throw new IllegalArgumentException(
                    "Invalid monitoring thresholds"
            );
        }

        if (connectTimeout.compareTo(Duration.ofSeconds(30)) > 0
                || requestTimeout.compareTo(Duration.ofSeconds(60)) > 0
                || connectTimeout.isNegative()
                || connectTimeout.isZero()
                || requestTimeout.isNegative()
                || requestTimeout.isZero()) {

            throw new IllegalArgumentException(
                    "Monitoring timeouts must be positive and within 30s connect and 60s request limits"
            );
        }

        if (targets.size() > 50) {
            throw new IllegalArgumentException(
                    "Maximum 50 monitoring targets supported"
            );
        }

        long distinctIds = targets.stream()
                .map(Target::serviceId)
                .distinct()
                .count();

        if (distinctIds != targets.size()) {
            throw new IllegalArgumentException(
                    "Duplicate monitoring target"
            );
        }
    }

    public record Target(
            UUID serviceId,
            URI url
    ) {

        public Target {

            Objects.requireNonNull(serviceId);
            Objects.requireNonNull(url);

            boolean validScheme =
                    "http".equalsIgnoreCase(url.getScheme())
                    || "https".equalsIgnoreCase(url.getScheme());

            if (!validScheme
                    || url.getHost() == null
                    || url.getUserInfo() != null
                    || url.getFragment() != null) {

                throw new IllegalArgumentException(
                        "Invalid health endpoint URI"
                );
            }
        }
    }
}