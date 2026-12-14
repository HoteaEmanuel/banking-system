package com.example.notification_service.service;

import com.example.notification_service.Notifier;
import com.example.notification_service.template.EmailTemplates;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * One listener per event topic; each turns the event into an email for the account's holder.
 * Listeners do not catch exceptions: a failure goes to the Kafka error handler (see KafkaErrorHandlingConfig), which
 * retries with backoff and then dead-letters the event. The event key passed to the Notifier makes a retry or a
 * redelivery skip the emails that already went out.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class NotificationEventConsumer {
    private final Notifier notifier;
    private final EmailTemplates templates;

    @KafkaListener(topics = "transaction.otp.generated")
    public void consumeTransactionOtpEvent(@Payload Map<String, Object> payload) {
        String accountNumber = (String) payload.get("accountNumber");
        String transactionId = (String) payload.get("transactionId");
        String otp = (String) payload.get("otp");
        log.info("Generating otp notification - transactionId: {}", transactionId);
        notifier.notifyAccount(accountNumber, "otp:" + transactionId,
                templates.otp(accountNumber, payload.get("amount"), String.valueOf(payload.get("reason")), otp));
    }

    @KafkaListener(topics = "transaction.completed")
    public void consumeTransactionCompletedEvent(@Payload Map<String, Object> payload) {
        String sender = (String) payload.get("senderAccountNumber");
        String receiver = (String) payload.get("receiverAccountNumber");
        String transactionId = (String) payload.get("transactionId");
        Object amount = payload.get("amount");
        log.info("Transaction completed - transactionId: {}", transactionId);

        // Two different people: try both even if the first fails, then report the failure so the event is retried.
        // The retry only sends what is still missing (see Notifier).
        RuntimeException failure = null;
        try {
            notifier.notifyAccount(sender, "debit:" + transactionId, templates.debit(sender, amount, transactionId));
        } catch (RuntimeException e) {
            failure = e;
        }
        try {
            notifier.notifyAccount(receiver, "credit:" + transactionId, templates.credit(receiver, amount, transactionId));
        } catch (RuntimeException e) {
            if (failure == null) failure = e;
            else failure.addSuppressed(e);
        }
        if (failure != null) throw failure;
    }

    @KafkaListener(topics = "fraud.detected")
    public void consumeFraudDetectedEvent(@Payload Map<String, Object> payload) {
        String accountNumber = (String) payload.get("accountNumber");
        String transactionId = String.valueOf(payload.get("transactionId"));
        log.info("Fraud detected - transactionId: {}", transactionId);
        notifier.notifyAccount(accountNumber, "fraud:" + transactionId,
                templates.accountBlocked(accountNumber, String.valueOf(payload.get("reason"))));
    }

    @KafkaListener(topics = "transaction.refunded")
    public void consumeTransactionRefundedEvent(@Payload Map<String, Object> payload) {
        String accountNumber = payload.get("accountNumber").toString();
        String transactionId = payload.get("transactionId").toString();
        notifier.notifyAccount(accountNumber, "refund:" + transactionId,
                templates.transferRefunded(accountNumber, payload.get("amount"), String.valueOf(payload.get("reason"))));
    }

    @KafkaListener(topics = "payment.completed")
    public void consumePaymentCompletedEvent(@Payload Map<String, Object> payload) {
        String paymentId = payload.get("paymentId").toString();
        String accountNumber = payload.get("accountNumber").toString();
        log.info("Payment completed - paymentId: {}", paymentId);
        notifier.notifyAccount(accountNumber, "payment.completed:" + paymentId, templates.paymentReceived(accountNumber,
                payload.get("amount"), payload.get("currency").toString(), payload.get("referenceNumber").toString()));
    }

    @KafkaListener(topics = "payment.failed")
    public void consumePaymentFailedEvent(@Payload Map<String, Object> payload) {
        String paymentId = payload.get("paymentId").toString();
        String accountNumber = payload.get("accountNumber").toString();
        log.info("Payment failed - paymentId: {}", paymentId);
        notifier.notifyAccount(accountNumber, "payment.failed:" + paymentId, templates.paymentFailed(accountNumber,
                payload.get("amount"), payload.get("currency").toString(), payload.get("referenceNumber").toString(), String.valueOf(payload.get("reason"))));
    }

    @KafkaListener(topics = "payment.refunded")
    public void consumePaymentRefundedEvent(@Payload Map<String, Object> payload) {
        String paymentId = payload.get("paymentId").toString();
        String accountNumber = payload.get("accountNumber").toString();
        log.info("Payment refunded - paymentId: {}", paymentId);
        notifier.notifyAccount(accountNumber, "payment.refunded:" + paymentId, templates.paymentRefunded(accountNumber,
                payload.get("amount"), payload.get("currency").toString(), payload.get("referenceNumber").toString(), String.valueOf(payload.get("reason"))));
    }
}
