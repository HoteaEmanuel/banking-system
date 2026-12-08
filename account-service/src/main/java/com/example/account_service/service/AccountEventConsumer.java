package com.example.account_service.service;


import com.example.account_service.exception.AccountNotActiveException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

@Service
@Slf4j
@RequiredArgsConstructor
public class AccountEventConsumer {
    private static final String TRANSACTION_CREDIT_FAILED_TOPIC = "transaction.credit.failed";
    private final AccountService accountService;
    private final KafkaTemplate<String, Object> kafkaTemplate;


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
        } catch (AccountNotActiveException e) {
            // Definite rejection (receiver blocked/closed/missing): do not retry, tell the
            // transaction service so it can fail the transaction and refund the sender.
            String transactionId = (String) payload.get("transactionId");
            log.warn("Receiver {} cannot be credited for transaction {}: {}", receiverAccount, transactionId,
                    e.getMessage());

            Map<String, Object> failed = new HashMap<>();
            failed.put("transactionId", transactionId);
            failed.put("receiverAccountNumber", receiverAccount);
            failed.put("amount", amount);
            failed.put("reason", "Receiver account is blocked, closed or does not exist");
            kafkaTemplate.send(TRANSACTION_CREDIT_FAILED_TOPIC, transactionId, failed);
        } catch (Exception e) {
            // Transient failure: rethrow so Kafka retries
            log.error("Error crediting account: {}", e.getMessage());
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
