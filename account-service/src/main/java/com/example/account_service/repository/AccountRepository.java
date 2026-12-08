package com.example.account_service.repository;

import com.example.account_service.dto.AccountResponseDTO;
import com.example.account_service.entity.Account;
import com.example.account_service.entity.AccountStatus;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface AccountRepository extends JpaRepository<Account, UUID> {
    boolean existsByEmail(@NotBlank(message = "Email is required") @Email(message = "Email must be valid") String email);

    boolean existsByAccountNumber(String accountNumber);

    Optional<Account> findByAccountNumber(String accountNumber);

    Optional<Account> findByAccountNumberAndAccountStatus(String accountNumber, AccountStatus accountStatus);

    /**
     * Atomic refund credit that works on ACTIVE and BLOCKED accounts (only CLOSED is excluded).
     * A single UPDATE, so it cannot write a stale status back over a concurrent block.
     * Returns the number of rows changed (0 = account missing or closed).
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Account a SET a.balance = a.balance + :amount, a.updatedAt = CURRENT_TIMESTAMP "
            + "WHERE a.accountNumber = :accountNumber AND a.accountStatus <> :closed")
    int refundIfNotClosed(@Param("accountNumber") String accountNumber,
                          @Param("amount") BigDecimal amount,
                          @Param("closed") AccountStatus closed);
}
