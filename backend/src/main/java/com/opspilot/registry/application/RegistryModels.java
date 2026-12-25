package com.opspilot.registry.application;

import com.opspilot.registry.domain.ServiceEnvironment;
import com.opspilot.registry.domain.ServiceStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public final class RegistryModels {

        private RegistryModels() {
        }

        public record RegisterService(

                        @NotBlank @Size(max = 63) @Pattern(regexp = "^[a-z][a-z0-9-]{0,62}$") String serviceKey,

                        @NotBlank @Size(max = 150) String displayName,

                        @NotNull ServiceEnvironment environment

        ) {
        }

        public record CreateDependency(

                        @NotNull UUID providerServiceId

        ) {
        }

        public record ServiceSummary(
                        UUID id,
                        String serviceKey,
                        String displayName,
                        ServiceEnvironment environment,
                        ServiceStatus status) {
        }

        public record ServicePage(
                        List<ServiceSummary> content,
                        int page,
                        int size,
                        long totalElements,
                        int totalPages) {
        }

        public record ImpactResponse(
                        ServiceSummary rootService,
                        int impactedCount,
                        List<ServiceSummary> impactedServices) {
        }

        public record DependencyView(
                        ServiceSummary service,
                        List<ServiceSummary> providers,
                        List<ServiceSummary> consumers) {
        }
}