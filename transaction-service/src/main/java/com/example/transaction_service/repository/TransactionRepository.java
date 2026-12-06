package com.example.transaction_service.repository;

import com.example.transaction_service.dto.TransactionResponse;
import com.example.transaction_service.entity.Transaction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Repository
public interface TransactionRepository extends JpaRepository<Transaction, UUID> {
    List<Transaction> findAllBySenderAccountNumber(String accountNumber);

    List<Transaction> findAllBySenderAccountNumberOrderByCreatedAtDesc(String accountNumber);
}
