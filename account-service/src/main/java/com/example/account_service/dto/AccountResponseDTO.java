package com.example.account_service.dto;

import io.swagger.v3.oas.annotations.media.Schema;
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
    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    private String id;
    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    private String accountNumber;
    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    private String userId;
    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    private String accountHolderName;
    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    private String email;
    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    private String phone;

    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    private AccountType accountType;

    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    private AccountStatus accountStatus;

    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    private BigDecimal balance;

    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    private BigDecimal dailyTransactionLimit;

    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    private LocalDateTime createdAt;
}
