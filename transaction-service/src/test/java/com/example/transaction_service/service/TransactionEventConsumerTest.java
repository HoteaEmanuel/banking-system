package com.example.transaction_service.service;

import com.example.transaction_service.entity.Transaction;
import com.example.transaction_service.entity.TransactionStatus;
import com.example.transaction_service.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.kafka.core.KafkaTemplate;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransactionEventConsumerTest {
    @Mock TransactionRepository repository;
    @Mock RedisTemplate<String, String> redis;
    @Mock ValueOperations<String, String> values;
    @Mock KafkaTemplate<String, Object> kafka;
    @Mock TransactionService transactionService;
    TransactionEventConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new TransactionEventConsumer(repository, redis, kafka, transactionService);
    }

    private static Map<String, Object> verificationEvent() {
        Map<String, Object> payload = new HashMap<>();
        payload.put("transactionId", "t1");
        payload.put("accountNumber", "111111111111");
        payload.put("amount", 900);
        payload.put("reason", "Unusual transaction amount");
        return payload;
    }

    private static Transaction transaction(TransactionStatus status) {
        Transaction t = new Transaction();
        t.setId("t1");
        t.setStatus(status);
        return t;
    }

    @Test
    void verificationRequestMovesAProcessingTransactionToPendingAndSendsASixDigitOtpThatExpiresInThreeMinutes() {
        Transaction t = transaction(TransactionStatus.PROCESSING);
        when(repository.findById("t1")).thenReturn(Optional.of(t));
        when(redis.opsForValue()).thenReturn(values);
        // capture at send time: the consumer removes the otp from the same map right after sending
        Map<String, Object>[] published = new Map[1];
        doAnswer(i -> {
            published[0] = new HashMap<>((Map<String, Object>) i.getArgument(2));
            return null;
        }).when(kafka).send(eq("transaction.otp.generated"), eq("t1"), any());

        consumer.consumeVerificationRequiredEvent(verificationEvent());

        assertThat(t.getStatus()).isEqualTo(TransactionStatus.PENDING_VERIFICATION);
        ArgumentCaptor<String> otp = ArgumentCaptor.forClass(String.class);
        verify(values).set(eq("verification:otpt1"), otp.capture(), eq(3L), eq(TimeUnit.MINUTES));
        assertThat(otp.getValue()).matches("\\d{6}");
        assertThat(published[0]).containsEntry("otp", otp.getValue()).containsEntry("transactionId", "t1")
                .containsEntry("accountNumber", "111111111111").containsEntry("amount", new BigDecimal("900"));
    }

    @Test
    void aTransactionThatIsNotProcessingAnymoreIsSkipped() {
        when(repository.findById("t1")).thenReturn(Optional.of(transaction(TransactionStatus.COMPLETED)));

        consumer.consumeVerificationRequiredEvent(verificationEvent());

        verifyNoInteractions(redis, kafka);
    }

    @Test
    void anUnknownTransactionMakesTheListenerFailSoKafkaCanRetry() {
        when(repository.findById("t1")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> consumer.consumeVerificationRequiredEvent(verificationEvent()))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void cleanFraudResultIsHandedToTheService() {
        consumer.consumeFraudCheckClean(Map.of("transactionId", "t1"));

        verify(transactionService).processCleanResult("t1");
    }

    @Test
    void creditFailureIsHandedToTheServiceWithItsReason() {
        consumer.consumeCreditFailed(Map.of("transactionId", "t1", "reason", "receiver blocked"));

        verify(transactionService).processCreditFailed("t1", "receiver blocked");
    }

    @Test
    void serviceFailuresAreRethrownSoTheMessageIsRetriedNotLost() {
        org.mockito.Mockito.doThrow(new IllegalStateException("boom")).when(transactionService).processCleanResult(anyString());

        assertThatThrownBy(() -> consumer.consumeFraudCheckClean(Map.of("transactionId", "t1")))
                .isInstanceOf(RuntimeException.class);
    }
}
