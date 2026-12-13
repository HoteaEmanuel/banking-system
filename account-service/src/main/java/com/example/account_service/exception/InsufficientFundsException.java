package com.example.account_service.exception;

/** The balance is lower than the amount to deduct. Mapped to HTTP 422. */
public class InsufficientFundsException extends RuntimeException {
    public InsufficientFundsException(String accountNumber) {
        super("Insufficient funds for account: " + accountNumber);
    }
}
