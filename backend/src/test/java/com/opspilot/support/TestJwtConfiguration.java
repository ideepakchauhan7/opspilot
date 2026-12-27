package com.opspilot.support;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.*;

import java.security.KeyPair;
import java.security.KeyPairGenerator;

import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@TestConfiguration(proxyBeanMethods = false)
public class TestJwtConfiguration {

    private static final String ISSUER =
            "https://opspilot-test.invalid";

    private static final KeyPair KEYS =
            generateKeys();

    @Bean
    JwtDecoder testJwtDecoder() {

        var decoder = NimbusJwtDecoder.withPublicKey(
                (RSAPublicKey) KEYS.getPublic()
        ).build();

        OAuth2TokenValidator<Jwt> audienceValidator =
                jwt -> jwt.getAudience().contains("opspilot-api")

                        ? OAuth2TokenValidatorResult.success()

                        : OAuth2TokenValidatorResult.failure(
                                new OAuth2Error(
                                        "invalid_token",
                                        "Invalid audience",
                                        null
                                )
                        );

        decoder.setJwtValidator(
                new DelegatingOAuth2TokenValidator<>(
                        JwtValidators.createDefaultWithIssuer(
                                ISSUER
                        ),
                        audienceValidator
                )
        );

        return decoder;
    }

    public static String token(String role) {

        return token(role, "opspilot-api");
    }

    public static String token(
            String role,
            String audience
    ) {

        var rsaKey = new RSAKey.Builder(
                (RSAPublicKey) KEYS.getPublic()
        )
                .privateKey(
                        (RSAPrivateKey) KEYS.getPrivate()
                )
                .keyID("opspilot-test-key")
                .build();

        var encoder = new NimbusJwtEncoder(
                new ImmutableJWKSet<>(
                        new JWKSet(rsaKey)
                )
        );

        Instant now = Instant.now();

        var claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject("test-user")
                .claim("azp", "opspilot-ui")
                .issuedAt(now)
                .expiresAt(now.plusSeconds(300))
                .audience(List.of(audience))
                .claim(
                        "realm_access",

                        Map.of(
                                "roles",
                                List.of(role)
                        )
                )
                .build();

        var headers = JwsHeader.with(
                SignatureAlgorithm.RS256
        ).build();

        return encoder.encode(
                JwtEncoderParameters.from(
                        headers,
                        claims
                )
        ).getTokenValue();
    }

    private static KeyPair generateKeys() {

        try {

            var generator =
                    KeyPairGenerator.getInstance("RSA");

            generator.initialize(2048);

            return generator.generateKeyPair();

        } catch (Exception exception) {

            throw new ExceptionInInitializerError(
                    exception
            );
        }
    }
}