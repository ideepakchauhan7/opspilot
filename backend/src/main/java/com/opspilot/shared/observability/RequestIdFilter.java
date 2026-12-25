package com.opspilot.shared.observability;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {

    public static final String ATTRIBUTE = "opspilot.requestId";

    private static final Logger log =
            LoggerFactory.getLogger(RequestIdFilter.class);

    @Override
    protected void doFilterInternal(

            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain chain

    ) throws ServletException, IOException {

        String requestId = UUID.randomUUID().toString();

        long started = System.nanoTime();

        request.setAttribute(ATTRIBUTE, requestId);

        response.setHeader("X-Request-Id", requestId);

        MDC.put("requestId", requestId);

        try {

            chain.doFilter(request, response);

        } finally {

            long durationMs = TimeUnit.NANOSECONDS.toMillis(
                    System.nanoTime() - started
            );

            log.info(
                    "HTTP request method={} status={} durationMs={}",
                    request.getMethod(),
                    response.getStatus(),
                    durationMs
            );

            MDC.remove("requestId");
        }
    }
}