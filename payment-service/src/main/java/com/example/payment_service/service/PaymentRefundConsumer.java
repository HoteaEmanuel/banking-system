package com.example.payment_service.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Service;

import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentRefundConsumer {
    private final PaymentService paymentService;

    /**
     * account-service publishes payment.credit.failed when a customer was charged but the account
     * could not be credited (closed or missing). The charge is refunded in Stripe.
     * Only the payment id is taken from the event; everything else is read from our own record.
     */
    @KafkaListener(topics = "payment.credit.failed")
    public void consumePaymentCreditFailed(@Payload Map<String, Object> payload) {
        Object paymentId = payload.get("paymentId");
        if (paymentId == null) {
            log.error("payment.credit.failed event without paymentId: {}", payload);
            return;
        }
        String reason = String.valueOf(payload.getOrDefault("reason", "Account could not be credited"));
        paymentService.refundPayment(paymentId.toString(), reason);
    }
}
