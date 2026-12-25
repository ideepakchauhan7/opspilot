package com.opspilot.monitoring.domain;

import jakarta.validation.constraints.*;
import java.util.UUID;

public record MonitoringPolicy(
        @NotNull Mode mode,
        @NotNull Boolean enabled,
        UUID endpointId,
        @Min(5) @Max(86400) int intervalSeconds,
        @Min(1) @Max(20) int failureThreshold,
        @Min(1) @Max(20) int recoveryThreshold
) {
    public enum Mode { PULL, PUSH }

    @AssertTrue(message = "Only pull policies require an approved endpoint")
    public boolean isEndpointValid() {
        return (mode == Mode.PULL) == (endpointId != null);
    }
}
