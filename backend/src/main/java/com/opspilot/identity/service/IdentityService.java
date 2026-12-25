package com.opspilot.identity.service;

import com.opspilot.identity.domain.AppIdentity;
import com.opspilot.identity.repository.IdentityRepository;

import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
public class IdentityService {

    private final IdentityRepository repository;

    public IdentityService(IdentityRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public AppIdentity resolve(Jwt jwt) {

        if (jwt == null
                || jwt.getIssuer() == null
                || jwt.getSubject() == null
                || jwt.getSubject().isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Invalid identity"
            );
        }

        // Accept human access tokens issued to the dashboard client.
        if (!"opspilot-ui".equals(
                jwt.getClaimAsString("azp"))) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Unsupported client"
            );
        }

        String issuer = jwt.getIssuer().toString();
        String subject = jwt.getSubject();

        return repository
                .findByIssuerAndSubject(issuer, subject)
                .orElseGet(() -> {
                    repository.insertIfAbsent(
                            UUID.randomUUID(),
                            issuer,
                            subject
                    );

                    return repository
                            .findByIssuerAndSubject(issuer, subject)
                            .orElseThrow();
                });
    }
}