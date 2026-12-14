package com.example.account_service.dto;

import com.example.account_service.entity.AccountType;
import jakarta.validation.constraints.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Getter
@AllArgsConstructor
@NoArgsConstructor
@Data
public class CreateAccountRequestDTO {
    @NotBlank(message = "Account Holder Name is required")
    @Size(min = 10, max = 100)
    private String accountHolderName;
    @NotBlank(message = "Email is required")
    @Email(message = "Email must be valid")
    private String email;
    @NotBlank(message = "Phone number is required")
    @Size(min = 10, max = 10, message = "Phone number must contain 10 digits")
    @Pattern(regexp = "^\\d{10}$", message = "Phone number must contain 10 digits")
    private String phone;

    @NotNull(message = "Initial deposit is required")
    @Positive(message = "Initial deposit must be positive")
    private BigDecimal initialDeposit;

    @NotNull
    private AccountType accountType;
}
