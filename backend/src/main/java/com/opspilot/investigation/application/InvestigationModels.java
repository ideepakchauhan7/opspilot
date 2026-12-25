package com.opspilot.investigation.application;

import java.util.List;
import java.util.UUID;

public final class InvestigationModels {

    private InvestigationModels() {
    }

    public record Evidence(
            String id,
            String kind,
            String text
    ) {
    }

    public record Context(
            UUID incidentId,
            List<Evidence> evidence
    ) {
    }

    public record Claim(
            String text,
            List<String> evidenceIds
    ) {
    }

    public record Hypothesis(
            String text,
            Confidence confidence,
            List<String> evidenceIds
    ) {
    }

    public enum Confidence {
        LOW,
        MEDIUM
    }

    public record Analysis(
            Claim summary,
            List<Hypothesis> hypotheses,
            List<Claim> nextSteps,
            List<String> limitations
    ) {
    }

    public enum Mode {
        RULE_BASED,
        LLM,
        RULE_BASED_FALLBACK
    }

    public record Response(
            UUID incidentId,
            Mode mode,
            Analysis analysis,
            String warning
    ) {
    }

    public record Result(
            UUID incidentId,
            Mode mode,
            Analysis analysis,
            String warning,
            List<Evidence> evidence
    ) {
    }
}