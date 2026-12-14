package com.example.payment_service.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashMap;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class PaymentRefundConsumerTest {
    @Mock PaymentService paymentService;
    @InjectMocks PaymentRefundConsumer consumer;

    @Test
    void creditFailureTriggersARefundOfThatPaymentWithTheGivenReason() {
        consumer.consumePaymentCreditFailed(Map.of("paymentId", "p1", "reason", "Account is closed"));

        verify(paymentService).refundPayment("p1", "Account is closed");
    }

    @Test
    void missingReasonGetsADefault() {
        consumer.consumePaymentCreditFailed(Map.of("paymentId", "p1"));

        verify(paymentService).refundPayment("p1", "Account could not be credited");
    }

    @Test
    void eventWithoutPaymentIdIsDroppedInsteadOfBlockingTheTopic() {
        Map<String, Object> payload = new HashMap<>();
        payload.put("reason", "x");

        consumer.consumePaymentCreditFailed(payload);

        verifyNoInteractions(paymentService);
    }
}
