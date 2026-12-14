package com.example.account_service.dto;

import com.example.account_service.entity.AccountType;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class CreateAccountRequestDTOTest {
    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    private boolean phoneIsRejected(String phone) {
        var dto = new CreateAccountRequestDTO("Alice Johnson", "alice@example.com", phone, BigDecimal.TEN, AccountType.CURRENT);
        return validator.validateProperty(dto, "phone").size() > 0;
    }

    @ParameterizedTest
    @CsvSource({"0712345678", "1234567890"})
    void acceptsTenDigits(String phone) {
        assertThat(phoneIsRejected(phone)).isFalse();
    }

    @ParameterizedTest
    @CsvSource({"abcdefghij", "07123 4567", "+712345678", "07123-4567", "071234567", "07123456789"})
    void rejectsAnythingButTenDigits(String phone) {
        assertThat(phoneIsRejected(phone)).isTrue();
    }
}
