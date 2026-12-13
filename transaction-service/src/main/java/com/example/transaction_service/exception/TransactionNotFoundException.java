package com.example.transaction_service.exception;

/** No transaction exists with the given id. Mapped to HTTP 404. */
public class TransactionNotFoundException extends RuntimeException {
    public TransactionNotFoundException(String transactionId) {
        super("Transaction not found: " + transactionId);
    }
}
