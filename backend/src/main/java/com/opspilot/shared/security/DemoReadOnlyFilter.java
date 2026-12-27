package com.opspilot.shared.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/** Demo restrictions apply even if an operator supplies an administrative token. */
final class DemoReadOnlyFilter extends OncePerRequestFilter {
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String path = request.getServletPath();
        boolean read = request.getMethod().equals("GET") || request.getMethod().equals("OPTIONS");
        boolean privateSettings = path.matches("/api/v1/projects/[^/]+/ai/?")
                || path.matches("/api/v1/services/[^/]+/monitoring(?:/.*)?")
                || path.matches("/api/v1/workspaces/[^/]+/members(?:/.*)?");
        if (path.startsWith("/api/") && (!read || privateSettings)) {
            SecurityErrors.forbidden(request, response, new AccessDeniedException("Read-only demo"));
            return;
        }
        chain.doFilter(request, response);
    }
}
