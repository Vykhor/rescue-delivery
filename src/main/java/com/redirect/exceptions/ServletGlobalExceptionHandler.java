package com.redirect.exceptions;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.Map;
import java.util.stream.Collectors;

@RestControllerAdvice
public class ServletGlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(ServletGlobalExceptionHandler.class);
    private static final String CODE = "code";
    private static final String SUGGESTION = "suggestion";
    private static final String INTERNAL_ERROR_DETAIL = "An unexpected error occurred.";

    /** Codes of the client errors raised by Spring MVC itself. */
    private static final Map<Integer, ErrorCode> CODES_BY_STATUS = Map.of(
            HttpStatus.BAD_REQUEST.value(), ErrorCode.INVALID_REQUEST,
            HttpStatus.NOT_FOUND.value(), ErrorCode.RESOURCE_NOT_FOUND,
            HttpStatus.METHOD_NOT_ALLOWED.value(), ErrorCode.METHOD_NOT_ALLOWED,
            HttpStatus.NOT_ACCEPTABLE.value(), ErrorCode.NOT_ACCEPTABLE,
            HttpStatus.UNSUPPORTED_MEDIA_TYPE.value(), ErrorCode.UNSUPPORTED_MEDIA_TYPE);

    @ExceptionHandler
    public ProblemDetail handle(ParcelNotFoundException e) {
        return problem(HttpStatus.NOT_FOUND, ErrorCode.PARCEL_NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler
    public ProblemDetail handle(ParcelNotEligibleException e) {
        return problem(HttpStatus.CONFLICT, ErrorCode.PARCEL_NOT_ELIGIBLE, e.getMessage());
    }

    @ExceptionHandler
    public ProblemDetail handle(IdempotencyKeyConflictException e) {
        return problem(HttpStatus.CONFLICT, ErrorCode.IDEMPOTENCY_KEY_CONFLICT, e.getMessage());
    }

    /** The suggestion is always present in the response, as {@code null} when no points remain. */
    @ExceptionHandler
    public ProblemDetail handle(PointFullException e) {
        ProblemDetail problem = problem(HttpStatus.CONFLICT, ErrorCode.POINT_FULL, e.getMessage());
        problem.setProperty(SUGGESTION, e.getSuggestion().orElse(null));
        return problem;
    }

    @ExceptionHandler
    public ProblemDetail handle(PointNotFoundException e) {
        return problem(HttpStatus.UNPROCESSABLE_ENTITY, ErrorCode.POINT_NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler
    public ProblemDetail handle(PointNotEligibleException e) {
        return problem(HttpStatus.UNPROCESSABLE_ENTITY, ErrorCode.POINT_NOT_ELIGIBLE, e.getMessage());
    }

    /** The cause is only logged: the response must not expose internal details. */
    @ExceptionHandler
    public ProblemDetail handle(Exception e) {
        LOG.error("Unexpected failure", e);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR, INTERNAL_ERROR_DETAIL);
    }

    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        if (status.is4xxClientError()) {
            ex.getBody().setDetail(ex.getAllErrors().stream()
                    .map(MessageSourceResolvable::getDefaultMessage)
                    .collect(Collectors.joining("; ")));
        }
        return super.handleHandlerMethodValidationException(ex, headers, status, request);
    }

    /** Adds the code to errors raised by Spring MVC itself. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex, Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        if (status.is5xxServerError()) {
            return super.handleExceptionInternal(ex, handle(ex), headers, status, request);
        }
        return super.handleExceptionInternal(ex, body, headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> createResponseEntity(
            Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ErrorCode code = CODES_BY_STATUS.get(status.value());
        if (body instanceof ProblemDetail problem && code != null) {
            problem.setProperty(CODE, code);
        }
        return super.createResponseEntity(body, headers, status, request);
    }

    private static ProblemDetail problem(HttpStatus status, ErrorCode code, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setProperty(CODE, code);
        return problem;
    }
}
