package com.example.fraud_service.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class FraudDetectionEventConsumerTest {
    @Mock FraudDetectionService fraudDetectionService;
    @InjectMocks FraudDetectionEventConsumer consumer;

    @Test
    void initiatedTransactionsAreHandedToTheFraudCheck() {
        Map<String, Object> payload = Map.of("transactionId", "t1");

        consumer.consumeTransactionInitiated(payload);

        verify(fraudDetectionService).checkTransaction(payload);
    }

    @Test
    void aFailedCheckIsRethrownSoKafkaRetriesInsteadOfLosingTheTransaction() {
        Map<String, Object> payload = Map.of("transactionId", "t1");
        doThrow(new IllegalStateException("account-service down")).when(fraudDetectionService).checkTransaction(payload);

        assertThatThrownBy(() -> consumer.consumeTransactionInitiated(payload)).isInstanceOf(RuntimeException.class);
    }
}
