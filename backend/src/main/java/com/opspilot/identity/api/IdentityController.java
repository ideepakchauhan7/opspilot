package com.opspilot.identity.api;

import com.opspilot.identity.service.IdentityService;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/identity")
public class IdentityController {

    private final IdentityService identities;

    public IdentityController(IdentityService identities) {
        this.identities = identities;
    }

    @GetMapping("/me")
    public IdentityResponse me(
            @AuthenticationPrincipal Jwt jwt
    ) {
        var identity = identities.resolve(jwt);

        return new IdentityResponse(
                identity.getId(),
                jwt.getClaimAsString("preferred_username")
        );
    }

    public record IdentityResponse(
            UUID id,
            String username
    ) {}
}