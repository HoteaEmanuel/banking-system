package com.example.notification_service.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Map;

@Service
@Slf4j
@RequiredArgsConstructor
public class NotificationEventConsumer {
    @Value("${otp.valid-minutes}")
    private Long otpValidMinutes;


    @KafkaListener(topics = "transaction.otp.generated")
    public void consumeTransactionOtpEvent(@Payload Map<String, Object> payload) {
        try {

            String accountNumber = (String) payload.get("accountNumber");
            String transactionId = (String) payload.get("transactionId");
            String otp = (String) payload.get("otp");
            String reason = (String) payload.get("reason");
            BigDecimal amount = (BigDecimal) payload.get("amount");
            log.info("Generating otp notification - transactionId: {}", transactionId);

            sendAlert("TRANSACTION VERIFICATION REQUIRED", String.format(
                            "Suspicious activity detected on your account. " + "Reason %s" + "A transaction of $s is pending verification. "
                                    + "Your OTP is: %s. Valid for %s minutes." + "If this wasn't you - ignore this message"),
                    accountNumber);


        } catch (Exception e) {
            log.error("ERROR SENDING OTP NOTIFICATION: {}", e.getMessage());
            throw new RuntimeException(e);
        }
    }

    private void sendAlert(String subject, String message, String accountNumber) {

    }
}
