package com.opspilot.integration.application;

import com.opspilot.integration.infrastructure
        .IntegrationGrantRepository;

import org.springframework.security.access
        .AccessDeniedException;

import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class IntegrationAccessService {

    private final IntegrationGrantRepository repository;

    public IntegrationAccessService(
            IntegrationGrantRepository repository
    ) {
        this.repository = repository;
    }

    @Transactional
    public void requireServiceAccess(
            Jwt jwt,
            UUID serviceId
    ) {
        String clientId = requireClaim(jwt, "azp");

        String serviceAccountClientId =
                requireClaim(jwt, "client_id");

        String subjectId = requireClaim(jwt, "sub");

        if (!clientId.equals(serviceAccountClientId)) {
            throw denied();
        }

        boolean allowed = repository.hasActiveGrant(
                clientId,
                subjectId,
                serviceId
        );

        if (!allowed) {
            throw denied();
        }
    }

    private String requireClaim(
            Jwt jwt,
            String claim
    ) {
        Object value = jwt.getClaims().get(claim);

        if (!(value instanceof String text)
                || text.isBlank()) {
            throw denied();
        }

        return text;
    }

    private AccessDeniedException denied() {
        return new AccessDeniedException(
                "Integration access denied"
        );
    }
}