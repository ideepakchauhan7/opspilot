package com.opspilot.incident.application;

import com.opspilot.incident.domain.IncidentSeverity;
import com.opspilot.incident.domain.IncidentStatus;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class IncidentModels {

        private IncidentModels() {
        }

        public record CreateIncident(

                        @NotNull UUID rootServiceId,

                        @NotBlank @Size(max = 200) String title,

                        @NotBlank @Size(max = 2000) String description,

                        @NotNull IncidentSeverity severity) {
        }

        public record ResolveIncident(

                        @NotBlank @Size(max = 2000) String resolutionNote) {
        }

        public record IncidentSummary(
                        UUID id,
                        UUID rootServiceId,
                        String title,
                        IncidentSeverity severity,
                        IncidentStatus status,
                        Instant createdAt,
                        Instant acknowledgedAt,
                        Instant resolvedAt,
                        Long version) {
        }

        public record IncidentDetail(
                        IncidentSummary incident,
                        String description,
                        String resolutionNote,
                        int impactedCount,
                        List<UUID> impactedServiceIds) {
        }

        public record IncidentPage(
                        List<IncidentSummary> content,
                        int page,
                        int size,
                        long totalElements,
                        int totalPages) {
        }

        public record HistoricalIncident(
                        UUID id,
                        IncidentSeverity severity,
                        Instant resolvedAt,
                        String resolutionNote) {
        }
}