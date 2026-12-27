package com.opspilot.shared.security;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import org.springframework.http.HttpMethod;

import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;

import org.springframework.security.web.SecurityFilterChain;

import org.springframework.web.cors.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;

@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class SecurityConfiguration {

        private static final Map<String, String> ROLE_MAPPING = Map.of(
                        "opspilot-viewer", "ROLE_VIEWER",
                        "opspilot-engineer", "ROLE_ENGINEER",
                        "opspilot-admin", "ROLE_ADMIN",
                        "opspilot-integration", "ROLE_INTEGRATION");

        @Bean
        public SecurityFilterChain securityFilterChain(
                        HttpSecurity http,
                        @Value("${opspilot.demo.enabled:false}") boolean demo,

                        @Qualifier("apiCorsConfiguration") CorsConfigurationSource corsSource

        ) throws Exception {

                if (demo) {
                        http.addFilterBefore(new DemoReadOnlyFilter(),
                                org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter.class);
                }

                http

                                .csrf(AbstractHttpConfigurer::disable)

                                .cors(cors -> cors.configurationSource(corsSource))

                                .sessionManagement(session -> session.sessionCreationPolicy(
                                                SessionCreationPolicy.STATELESS))

                                .formLogin(AbstractHttpConfigurer::disable)

                                .httpBasic(AbstractHttpConfigurer::disable)

                                .authorizeHttpRequests(auth -> auth

                                                .requestMatchers(
                                                                HttpMethod.GET,
                                                                "/actuator/health",
                                                                "/actuator/health/liveness",
                                                                "/actuator/health/readiness")
                                                .permitAll()

                                                .requestMatchers(
                                                                HttpMethod.GET,
                                                                "/actuator/info",
                                                                "/actuator/metrics",
                                                                "/actuator/metrics/**",
                                                                "/actuator/prometheus")
                                                .hasRole("ADMIN")

                                                .requestMatchers(
                                                                HttpMethod.POST,
                                                                "/api/v1/services",
                                                                "/api/v1/services/*/dependencies")
                                                .hasRole("ADMIN")

                                                .requestMatchers(
                                                                HttpMethod.POST,
                                                                "/api/v1/incidents",
                                                                "/api/v1/incidents/*/investigate")
                                                .hasAnyRole("ENGINEER", "ADMIN")

                                                .requestMatchers(
                                                                HttpMethod.PATCH,
                                                                "/api/v1/incidents/*/acknowledge",
                                                                "/api/v1/incidents/*/resolve")
                                                .hasAnyRole("ENGINEER", "ADMIN")

                                                .requestMatchers(
                                                                HttpMethod.GET,
                                                                "/api/v1/services",
                                                                "/api/v1/services/*",
                                                                "/api/v1/services/*/impact",
                                                                "/api/v1/incidents",
                                                                "/api/v1/incidents/*",
                                                                "/api/v1/monitoring",
                                                                "/api/v1/monitoring/*",
                                                                "/api/v1/services/*/dependencies")
                                                .hasAnyRole(
                                                                "VIEWER", "ENGINEER", "ADMIN")
                                                .requestMatchers(
                                                                HttpMethod.GET,
                                                                "/api/v1/integrations/services/*/access")
                                                .hasRole("INTEGRATION")

                                                .requestMatchers(HttpMethod.POST,
                                                                "/api/v1/integrations/services/*/events")
                                                .hasRole("INTEGRATION")

                                                .requestMatchers("/api/v1/services/*/monitoring/**", "/api/v1/projects/*/ai")
                                                .hasRole("ADMIN")

                                                .requestMatchers("/api/v1/integrations/**")
                                                .denyAll()
                                                .requestMatchers(
                                                                "/api/v1/identity/me",
                                                                "/api/v1/workspaces",
                                                                "/api/v1/workspaces/**",
                                                                "/api/v1/invitations/accept")
                                                .hasAnyRole("VIEWER", "ENGINEER", "ADMIN")

                                                .anyRequest().denyAll())

                                .exceptionHandling(errors -> errors

                                                .authenticationEntryPoint(
                                                                SecurityErrors::unauthorized)

                                                .accessDeniedHandler(
                                                                SecurityErrors::forbidden))

                                .oauth2ResourceServer(oauth -> oauth

                                                .authenticationEntryPoint(
                                                                SecurityErrors::unauthorized)

                                                .accessDeniedHandler(
                                                                SecurityErrors::forbidden)

                                                .jwt(jwt -> jwt
                                                                .jwtAuthenticationConverter(
                                                                                jwtAuthenticationConverter())));

                return http.build();
        }

        private JwtAuthenticationConverter jwtAuthenticationConverter() {

                var converter = new JwtAuthenticationConverter();

                converter.setJwtGrantedAuthoritiesConverter(jwt -> {

                        List<GrantedAuthority> authorities = new ArrayList<>();

                        Object claim = jwt.getClaims().get(
                                        "realm_access");

                        if (claim instanceof Map<?, ?> realmAccess
                                        && realmAccess.get("roles") instanceof Collection<?> roles) {

                                if (roles.contains("opspilot-integration")) {
                                        return List.of(
                                                        new SimpleGrantedAuthority(
                                                                        "ROLE_INTEGRATION"));
                                }

                                for (Object role : roles) {

                                        String authority = ROLE_MAPPING.get(
                                                        String.valueOf(role));

                                        if (authority != null) {

                                                authorities.add(
                                                                new SimpleGrantedAuthority(
                                                                                authority));
                                        }
                                }
                        }

                        return authorities;
                });

                return converter;
        }

        @Bean
        public CorsConfigurationSource apiCorsConfiguration(

                        @Value("${opspilot.security.allowed-origins:http://localhost:5173}") String origins) {

                var configuration = new CorsConfiguration();

                List<String> allowedOrigins = Arrays.stream(origins.split(","))
                                .map(String::trim)
                                .filter(origin -> !origin.isBlank())
                                .toList();

                if (allowedOrigins.contains("*")) {

                        throw new IllegalArgumentException(
                                        "Wildcard CORS origins are not permitted");
                }

                configuration.setAllowedOrigins(allowedOrigins);

                configuration.setAllowedMethods(
                                List.of("GET", "POST", "PATCH", "PUT", "DELETE", "OPTIONS"));

                configuration.setAllowedHeaders(
                                List.of(
                                                "Authorization",
                                                "X-OpsPilot-Project",
                                                "Content-Type",
                                                "Accept"));

                configuration.setExposedHeaders(
                                List.of("X-Request-Id", "Retry-After"));

                configuration.setAllowCredentials(false);

                configuration.setMaxAge(3600L);

                var source = new UrlBasedCorsConfigurationSource();

                source.registerCorsConfiguration(
                                "/api/**",
                                configuration);

                return source;
        }
}