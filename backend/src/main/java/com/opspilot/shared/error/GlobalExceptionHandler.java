package com.opspilot.shared.error;

import com.opspilot.shared.observability.RequestIdFilter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;

import org.springframework.http.*;
import org.springframework.security.access.AccessDeniedException;

import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.sql.SQLException;

@RestControllerAdvice
public class GlobalExceptionHandler
        extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(
            GlobalExceptionHandler.class);

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Object> handleConstraint(
            DataIntegrityViolationException exception,
            WebRequest request) {

        Throwable cause = exception;

        while (cause != null) {

            if (cause instanceof SQLException sqlException
                    && "23505".equals(
                            sqlException.getSQLState())) {

                return problem(
                        HttpStatus.CONFLICT,
                        "The requested record already exists",
                        request);
            }

            cause = cause.getCause();
        }

        log.error("Database integrity operation failed");

        return problem(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Database operation failed",
                request);
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<Object> handleConcurrentUpdate(
            OptimisticLockingFailureException exception,
            WebRequest request) {

        return problem(
                HttpStatus.CONFLICT,
                "The record was updated concurrently. Refresh and retry.",
                request);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail handleAccessDenied(
            AccessDeniedException exception) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.FORBIDDEN,
                "Integration access denied");

        problem.setTitle("Forbidden");

        return problem;
    }

    private ResponseEntity<Object> problem(
            HttpStatus status,
            String detail,
            WebRequest request) {

        return createResponseEntity(
                ProblemDetail.forStatusAndDetail(
                        status,
                        detail),
                new HttpHeaders(),
                status,
                request);
    }

    @Override
    protected ResponseEntity<Object> createResponseEntity(
            Object body,
            HttpHeaders headers,
            HttpStatusCode statusCode,
            WebRequest request) {

        if (body instanceof ProblemDetail problem) {

            problem.setProperty(
                    "requestId",

                    request.getAttribute(
                            RequestIdFilter.ATTRIBUTE,
                            RequestAttributes.SCOPE_REQUEST));

            if (statusCode.is5xxServerError()) {

                problem.setDetail(
                        "The request could not be completed");
            }
        }

        return super.createResponseEntity(
                body,
                headers,
                statusCode,
                request);
    }
}