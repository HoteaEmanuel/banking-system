package com.example.account_service.exception;

/**
 * The account cannot receive money: it does not exist, is BLOCKED or is CLOSED.
 * A definite rejection (as opposed to a transient failure that should be retried).
 */
public class AccountNotActiveException extends RuntimeException {
    public AccountNotActiveException(String accountNumber) {
        super("Account not found or not active: " + accountNumber);
    }
}
