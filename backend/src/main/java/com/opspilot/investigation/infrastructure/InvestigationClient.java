package com.opspilot.investigation.infrastructure;

import com.opspilot.investigation.application.ProviderSettings.Selection;
import jakarta.annotation.PreDestroy;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static com.opspilot.investigation.application
        .InvestigationModels.*;

@Component
public class InvestigationClient implements AutoCloseable {

    private final boolean enabled;

    private final HttpClient httpClient;

    private final RestClient client;

    public InvestigationClient(

            @Value("${opspilot.ai.enabled:false}")
            boolean enabled,

            @Value("${opspilot.ai.base-url:http://127.0.0.1:8090}")
            String baseUrl,

            @Value("${opspilot.ai.internal-token:}")
            String token
    ) {

        this.enabled = enabled;

        if (enabled && token.length() < 24) {

            throw new IllegalArgumentException(
                    "Invalid AI internal token"
            );
        }

        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();

        var factory =
                new JdkClientHttpRequestFactory(httpClient);

        factory.setReadTimeout(Duration.ofSeconds(35));

        this.client = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .defaultHeader("X-Internal-Token", token)
                .build();
    }

    public Response investigate(Context context) {
        return investigate(context, null);
    }

    public Response investigate(Context context, Selection selection) {

        if (!enabled) {

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "AI investigation service is disabled"
            );
        }

        Response response;

        try {

            response = client.post()
                    .uri("/internal/v1/investigate")
                    .headers(headers -> {
                        if (selection != null) {
                            headers.set("X-AI-Provider", selection.provider().name());
                            if (selection.model() != null) {
                                headers.set("X-AI-Model", selection.model());
                            }
                            if (selection.apiKey() != null) {
                                headers.setBearerAuth(selection.apiKey());
                            }
                        }
                    })
                    .body(context)
                    .retrieve()
                    .body(Response.class);

        } catch (RestClientException exception) {

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Investigation service is unavailable"
            );
        }

        if (!isValid(context, response)) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Invalid investigation response"
            );
        }

        return response;
    }

    private boolean isValid(
            Context context,
            Response response
    ) {

        if (response == null
                || !context.incidentId()
                        .equals(response.incidentId())
                || response.mode() == null
                || response.analysis() == null) {

            return false;
        }

        var analysis = response.analysis();

        if (analysis.summary() == null
                || analysis.hypotheses() == null
                || analysis.nextSteps() == null
                || analysis.limitations() == null) {

            return false;
        }

        Set<String> allowedIds =
                context.evidence()
                        .stream()
                        .map(Evidence::id)
                        .collect(Collectors.toSet());

        if (!validReferences(
                analysis.summary().evidenceIds(),
                allowedIds
        )) {
            return false;
        }

        for (var hypothesis : analysis.hypotheses()) {

            if (hypothesis == null
                    || hypothesis.confidence() == null
                    || !validReferences(
                            hypothesis.evidenceIds(),
                            allowedIds
                    )) {

                return false;
            }
        }

        for (var step : analysis.nextSteps()) {

            if (step == null
                    || !validReferences(
                            step.evidenceIds(),
                            allowedIds
                    )) {

                return false;
            }
        }

        return !analysis.nextSteps().isEmpty()
                && !analysis.limitations().isEmpty();
    }

    private boolean validReferences(
            List<String> references,
            Set<String> allowedIds
    ) {

        return references != null
                && !references.isEmpty()
                && allowedIds.containsAll(references);
    }

    @Override
    @PreDestroy
    public void close() {
        httpClient.close();
    }
}