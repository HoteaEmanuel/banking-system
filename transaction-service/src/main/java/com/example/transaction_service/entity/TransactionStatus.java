package com.example.transaction_service.entity;

/**
 * Transaction Lifecycle : PENDING -> PROCESSING -> COMPLETED ( clean transaction)
 *                                               -> PENDING_VERIFICATION ( suspicious detected )
 *                                                    -> COMPLETED ( verified )
                                                      -> FAILED ( SAGA REFUND )
                                                 -> FAILED
                                                 -> FLAGGED
 */
public enum TransactionStatus {
    PENDING,
    PROCESSING,
    COMPLETED,
    PENDING_VERIFICATION,
    FAILED,
    FLAGGED
}
