package com.example.transaction_service.exception;

import feign.FeignException;
import feign.RetryableException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
@Slf4j
public class GlobalTransactionException extends ResponseEntityExceptionHandler {

    @ExceptionHandler(TransactionNotFoundException.class)
    public ProblemDetail handleNotFound(TransactionNotFoundException e) {
        return problem(HttpStatus.NOT_FOUND, "Transaction not found", e.getMessage());
    }

    @ExceptionHandler(InvalidTransactionStateException.class)
    public ProblemDetail handleInvalidState(InvalidTransactionStateException e) {
        return problem(HttpStatus.CONFLICT, "Invalid transaction state", e.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail handleIllegalArgument(IllegalArgumentException e) {
        return problem(HttpStatus.BAD_REQUEST, "Invalid request", e.getMessage());
    }

    /** account-service is down or unreachable (connection refused / timeout): nothing was changed. */
    @ExceptionHandler(RetryableException.class)
    public ProblemDetail handleAccountServiceUnavailable(RetryableException e) {
        log.error("account-service unreachable: {}", e.getMessage());
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "Account service unavailable",
                "The account service cannot be reached right now, please try again later");
    }

    /** account-service answered with an error: translate it instead of leaking a 500. */
    @ExceptionHandler(FeignException.class)
    public ProblemDetail handleAccountServiceError(FeignException e) {
        log.warn("account-service responded with status {}: {}", e.status(), e.getMessage());
        return switch (e.status()) {
            case 404 -> problem(HttpStatus.NOT_FOUND, "Account not found",
                    "The account does not exist");
            case 409 -> problem(HttpStatus.CONFLICT, "Account not active",
                    "The account does not exist or is not active (blocked or closed)");
            case 422 -> problem(HttpStatus.UNPROCESSABLE_ENTITY, "Insufficient funds",
                    "The sender account has insufficient funds");
            case 400 -> problem(HttpStatus.BAD_REQUEST, "Invalid request",
                    "The account service rejected the request");
            default -> problem(HttpStatus.BAD_GATEWAY, "Account service error",
                    "The account service failed to process the request");
        };
    }


    /** Bean validation failures on @Valid request bodies: lists every invalid field. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex,
            HttpHeaders headers, HttpStatusCode status,
            WebRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(f -> errors.putIfAbsent(f.getField(), f.getDefaultMessage()));
        ProblemDetail body = problem(HttpStatus.BAD_REQUEST, "Validation failed",
                "One or more fields are invalid");
        body.setProperty("errors", errors);
        return ResponseEntity.badRequest().headers(headers).body(body);
    }

    /** Last resort: log the details, but never leak them to the client. */
    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception e) {
        log.error("Unexpected error", e);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "Internal server error",
                "An unexpected error occurred");
    }

    private ProblemDetail problem(HttpStatus status, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }
}
