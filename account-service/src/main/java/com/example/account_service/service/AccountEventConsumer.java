package com.example.account_service.service;


import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Map;

@Service
@Slf4j
@RequiredArgsConstructor
public class AccountEventConsumer {
    private final AccountService accountService;


    /**
     * Consume transaction.completed event from kafka
     * Credits receiver account
     *
     * @param payload
     */
    @KafkaListener(topics = "transaction.completed")
    public void consumeTransactionCompleted(
            @Payload Map<String, Object> payload
    ) {
        String receiverAccount = (String) payload.get("receiverAccountNumber");
        BigDecimal amount = new BigDecimal(payload.get("amount").toString());

        log.info("Crediting account: {} amount: {}", receiverAccount, amount);
        try {
            accountService.creditBalance(receiverAccount, amount);
        } catch (Exception e) {
            log.error("Error crediting account: ", e.getMessage());
            throw e;
        }

    }

    /**
     * Consume fraud.detected event from Kafka
     * Blocks the account
     *
     * @param payload
     */
    @KafkaListener(topics = "fraud.detected")
    public void consumeFraudDetected(
            @Payload Map<String, Object> payload
    ) {
        try {
            String accountNumber = (String) payload.get("accountNumber");
            if (accountNumber == null || accountNumber.isBlank()) {
                throw new IllegalArgumentException("fraud.detected event without accountNumber: " + payload);
            }
            log.info("Fraud detected - blocking account: {}", accountNumber);

            accountService.blockAccount(accountNumber);

        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
