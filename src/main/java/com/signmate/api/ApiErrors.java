package com.signmate.api;

import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class ApiErrors {

    @ExceptionHandler(ApiException.class)
    ResponseEntity<?> api(ApiException e) {
        var body = new java.util.LinkedHashMap<String, Object>(e.details);

        body.putAll(ErrorBody.of(e.status.value(), e.code, e.getMessage()));

        return ResponseEntity.status(e.status).body(body);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<?> validation(MethodArgumentNotValidException e) {
        return error(
            HttpStatus.BAD_REQUEST,
            "VALIDATION_ERROR",
            e
                .getBindingResult()
                .getFieldErrors()
                .stream()
                .map((f) -> f.getField() + ": " + f.getDefaultMessage())
                .sorted()
                .findFirst()
                .orElse("Invalid request")
        );
    }

    @ExceptionHandler({
        HttpMessageNotReadableException.class,
        MethodArgumentTypeMismatchException.class,
        org.springframework.web.bind.MissingServletRequestParameterException.class,
        org.springframework.web.bind.MissingRequestHeaderException.class,
        jakarta.validation.ConstraintViolationException.class
    })
    ResponseEntity<?> malformed(Exception e) {
        return error(
            HttpStatus.BAD_REQUEST,
            "VALIDATION_ERROR",
            "Invalid request payload or parameter"
        );
    }

    @ExceptionHandler({
        DataIntegrityViolationException.class,
        org.springframework.orm.ObjectOptimisticLockingFailureException.class
    })
    ResponseEntity<?> conflict(Exception e) {
        String constraint = "unknown";

        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof org.hibernate.exception.ConstraintViolationException violation) {
                String raw = violation.getConstraintName();

                if (raw != null) {
                    var match = java.util.regex.Pattern.compile(
                        "[A-Za-z_][A-Za-z0-9_.-]{0,127}"
                    ).matcher(raw);

                    if (match.lookingAt()) {
                        constraint = match.group();
                    }
                }

                break;
            }
        }

        org.slf4j.LoggerFactory.getLogger(ApiErrors.class).warn(
            "Database conflict constraint={} requestId={}",
            constraint,
            org.slf4j.MDC.get("requestId"),
            e
        );

        return error(HttpStatus.CONFLICT, "Conflicting update; reload and retry");
    }

    private ResponseEntity<?> error(HttpStatus status, String message) {
        return error(status, status.name(), message);
    }

    private ResponseEntity<?> error(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status).body(ErrorBody.of(status.value(), code, message));
    }

    @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
    ResponseEntity<?> denied(Exception e) {
        return error(HttpStatus.FORBIDDEN, "FORBIDDEN", "Access denied");
    }

    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    ResponseEntity<?> missing(Exception e) {
        return error(HttpStatus.NOT_FOUND, "NOT_FOUND", "Resource not found");
    }

    @ExceptionHandler(org.springframework.web.HttpRequestMethodNotSupportedException.class)
    ResponseEntity<?> method(Exception e) {
        return error(
            HttpStatus.METHOD_NOT_ALLOWED,
            "METHOD_NOT_ALLOWED",
            "HTTP method not supported"
        );
    }

    @ExceptionHandler(org.springframework.web.HttpMediaTypeNotSupportedException.class)
    ResponseEntity<?> media(Exception e) {
        return error(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Unsupported media type");
    }

    @ExceptionHandler(org.springframework.web.HttpMediaTypeNotAcceptableException.class)
    ResponseEntity<?> accept(Exception e) {
        return error(HttpStatus.NOT_ACCEPTABLE, "Requested representation unavailable");
    }

    @ExceptionHandler(
        org.springframework.web.context.request.async.AsyncRequestTimeoutException.class
    )
    ResponseEntity<?> timeout(Exception e) {
        return error(HttpStatus.SERVICE_UNAVAILABLE, "Request timed out");
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<?> unexpected(Exception e) {
        org.slf4j.LoggerFactory.getLogger(ApiErrors.class).error(
            "Unhandled API failure requestId={}",
            org.slf4j.MDC.get("requestId"),
            e
        );

        return error(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Unexpected server error");
    }
}
