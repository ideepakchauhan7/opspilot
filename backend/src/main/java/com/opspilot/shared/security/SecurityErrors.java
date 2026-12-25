package com.opspilot.shared.security;

import com.opspilot.shared.observability.RequestIdFilter;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;

import org.springframework.security.oauth2.server.resource.web
        .BearerTokenAuthenticationEntryPoint;

import org.springframework.security.oauth2.server.resource.web
        .access.BearerTokenAccessDeniedHandler;

import java.io.IOException;

public final class SecurityErrors {

    private SecurityErrors() {
    }

    public static void unauthorized(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException exception
    ) throws IOException {

        new BearerTokenAuthenticationEntryPoint()
                .commence(request, response, exception);

        writeProblem(
                request,
                response,
                401,
                "Unauthorized",
                "A valid access token is required"
        );
    }

    public static void forbidden(
            HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException exception
    ) throws IOException {

        new BearerTokenAccessDeniedHandler()
                .handle(request, response, exception);

        writeProblem(
                request,
                response,
                403,
                "Forbidden",
                "Insufficient permissions"
        );
    }

    private static void writeProblem(
            HttpServletRequest request,
            HttpServletResponse response,
            int status,
            String title,
            String detail
    ) throws IOException {

        if (response.isCommitted()) {
            return;
        }

        response.setStatus(status);

        response.setContentType("application/problem+json");

        response.setCharacterEncoding("UTF-8");

        Object requestId = request.getAttribute(
                RequestIdFilter.ATTRIBUTE
        );

        response.getWriter().write("""
                {
                    "type": "about:blank",
                    "title": "%s",
                    "status": %d,
                    "detail": "%s",
                    "requestId": "%s"
                }
                """.formatted(
                        title,
                        status,
                        detail,
                        requestId
                ));
    }
}