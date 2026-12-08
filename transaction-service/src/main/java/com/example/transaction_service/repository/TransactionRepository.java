package com.example.transaction_service.repository;

import com.example.transaction_service.dto.TransactionResponse;
import com.example.transaction_service.entity.Transaction;
import com.example.transaction_service.entity.TransactionStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Repository
public interface TransactionRepository extends JpaRepository<Transaction, UUID> {
    List<Transaction> findAllBySenderAccountNumber(String accountNumber);

    List<Transaction> findAllBySenderAccountNumberOrderByCreatedAtDesc(String accountNumber);

    /**
     * Atomic compare-and-set on the status. Returns 1 if this caller moved the transaction
     * from {@code from} to {@code to}, 0 if it was not in {@code from}. Only the caller that
     * gets 1 may run the side effects of the transition.
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Transaction t SET t.status = :to WHERE t.id = :id AND t.status = :from")
    int transition(@Param("id") String id,
                   @Param("from") TransactionStatus from,
                   @Param("to") TransactionStatus to);
}
