package com.example.transaction_service.exception;

/** The transaction is not in a state that allows the requested operation. Mapped to HTTP 409. */
public class InvalidTransactionStateException extends RuntimeException {
    public InvalidTransactionStateException(String message) {
        super(message);
    }
}
