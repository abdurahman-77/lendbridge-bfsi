package com.lendbridge.adapter.in.web;

import com.lendbridge.domain.exception.ApplicationNotFoundException;
import com.lendbridge.domain.exception.DuplicateApplicationException;
import com.lendbridge.domain.exception.IdempotencyConflictException;
import com.lendbridge.domain.exception.IllegalStateTransitionException;
import com.lendbridge.domain.exception.InvalidNicException;
import com.lendbridge.domain.exception.LendBridgeException;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

import java.net.URI;
import java.util.List;
import java.util.Map;

/** RFC 7807 problem responses. Rejected values are never echoed back (they may be PII). */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(LendBridgeException.class)
    ProblemDetail business(LendBridgeException ex) {
        HttpStatus status = switch (ex) {
            case InvalidNicException e -> HttpStatus.BAD_REQUEST;
            case ApplicationNotFoundException e -> HttpStatus.NOT_FOUND;
            case DuplicateApplicationException e -> HttpStatus.CONFLICT;
            case IllegalStateTransitionException e -> HttpStatus.CONFLICT;
            case IdempotencyConflictException e -> HttpStatus.UNPROCESSABLE_ENTITY;
        };
        return problem(status, ex.errorCode(), ex.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail invalidBody(MethodArgumentNotValidException ex) {
        ProblemDetail pd = problem(HttpStatus.BAD_REQUEST, "LB-400-VALIDATION", "Request validation failed");
        List<Map<String, String>> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> Map.of("field", fe.getField(), "message", String.valueOf(fe.getDefaultMessage())))
                .toList();
        pd.setProperty("errors", errors);
        return pd;
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ProblemDetail badArgument(IllegalArgumentException ex) {
        return problem(HttpStatus.BAD_REQUEST, "LB-400-ARG", ex.getMessage());
    }

    @ExceptionHandler({HandlerMethodValidationException.class, ConstraintViolationException.class})
    ProblemDetail invalidParams(Exception ex) {
        return problem(HttpStatus.BAD_REQUEST, "LB-400-VALIDATION", "Request parameter validation failed");
    }

    @ExceptionHandler({DataIntegrityViolationException.class, OptimisticLockingFailureException.class})
    ProblemDetail concurrency(Exception ex) {
        log.warn("Concurrent modification: {}", ex.getClass().getSimpleName());
        return problem(HttpStatus.CONFLICT, "LB-409-CONCURRENT", "Concurrent request; please retry");
    }

    private static ProblemDetail problem(HttpStatus status, String code, String detail) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(status, detail);
        pd.setType(URI.create("https://lendbridge.dev/errors/" + code));
        pd.setTitle(status.getReasonPhrase());
        pd.setProperty("code", code);
        return pd;
    }
}
