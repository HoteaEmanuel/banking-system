package com.example.transaction_service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** OTP in Request Body for security  **/
public record VerifyOtpRequest(
        @NotBlank @Pattern(regexp = "^\\d{6}$", message = "must be 6 digits") String otp) {}
