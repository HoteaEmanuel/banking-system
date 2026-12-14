package com.example.account_service.dto;

import com.example.account_service.entity.AccountStatus;
import com.example.account_service.entity.AccountType;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@AllArgsConstructor
@Getter
@Setter
@NoArgsConstructor
public class AccountResponseDTO {
    private String id;
    private String accountNumber;
    private String userId;
    private String accountHolderName;
    private String email;
    private String phone;

    private AccountType accountType;

    private AccountStatus accountStatus;

    private BigDecimal balance;

    private BigDecimal dailyTransactionLimit;

    private LocalDateTime createdAt;
}
