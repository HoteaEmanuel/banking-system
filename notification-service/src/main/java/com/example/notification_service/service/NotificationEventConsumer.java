package com.example.notification_service.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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
            BigDecimal amount = new BigDecimal(String.valueOf(payload.get("amount")));
            log.info("Generating otp notification - transactionId: {}", transactionId);

            sendAlert("TRANSACTION VERIFICATION REQUIRED", String.format(
                            "Suspicious activity detected on your account. " + "Reason %s" + "A transaction of %s is pending verification. "
                                    + "Your OTP is: %s. Valid for %s minutes." + "If this wasn't you - ignore this message",
                            reason, amount, otp, otpValidMinutes),
                    accountNumber);


        } catch (Exception e) {
            log.error("ERROR SENDING OTP NOTIFICATION: {}", e.getMessage());
            throw new RuntimeException(e);
        }
    }

    @KafkaListener(topics = "transaction.completed")
    public void consumeTransactionCompletedEvent(@Payload Map<String, Object> payload) {
        try {
            String senderAccountNumber = (String) payload.get("senderAccountNumber");
            String receiverAccountNumber = (String) payload.get("receiverAccountNumber");
            String transactionId = (String) payload.get("transactionId");
            BigDecimal amount = new BigDecimal(String.valueOf(payload.get("amount")));
            log.info("Transaction completed - transactionId: {}", transactionId);
            sendAlert("DEBIT ALERT",
                    String.format("%s debited from account %s", amount, senderAccountNumber), senderAccountNumber);

            sendAlert("CREDIT ALERT", receiverAccountNumber,
                    String.format("%s credited to account %s", amount, receiverAccountNumber));

        } catch (Exception e) {
            log.error("Error sending transaction completed notification: {}", e.getMessage());
        }

    }

    @KafkaListener(topics = "fraud.detected")
    public void consumeFraudDetectedEvent(@Payload Map<String, Object> payload) {
        try {
            String accountNumber = (String) payload.get("accountNumber");
            String transactionId = (String) payload.get("transactionId");
            String reason = payload.get("reason").toString();
            log.info("Fraud detected - transactionId: {}", transactionId);
            sendAlert("SUSPICIOUS ACTIVITY DETECTED",
                    String.format("Your account %s has been blocked! Reason %s. Contact your bank immediately ",
                            accountNumber, reason),
                    accountNumber);
        } catch (Exception e) {
            log.error("Error sending fraud detected - account blocking notification: {}", e.getMessage());
        }
    }

    @KafkaListener(topics = "transaction.refunded")
    public void consumeTransactionRefundedEvent(@Payload Map<String, Object> payload) {
        try {
            String transactionId = payload.get("transactionId").toString();
            String accountNumber = payload.get("accountNumber").toString();
            String amount = payload.get("amount").toString();
            String reason = payload.get("reason").toString();
            sendAlert("REFUND PROCESSED",
                    String.format("Your transaction was cancelled. " +
                                    "Reason %s" +
                                    " %s was refunded with amount %s.", reason,
                            accountNumber, amount), accountNumber);
        } catch (Exception e) {
            log.error("Error sending transaction refunded notification: {} ", e.getMessage());
        }
    }

    @KafkaListener(topics = "payment.completed")
    public void consumePaymentCompletedEvent(@Payload Map<String, Object> payload) {
        try {
            String paymentId = payload.get("paymentId").toString();
            String referenceNumber = payload.get("referenceNumber").toString();
            String accountNumber = payload.get("accountNumber").toString();
            String amount = payload.get("amount").toString();
            String currency = payload.get("currency").toString().toUpperCase();
            log.info("Payment completed - paymentId: {}", paymentId);

            sendAlert("PAYMENT RECEIVED",
                    String.format("%s %s was added to account %s. Reference: %s.", amount, currency,
                            accountNumber, referenceNumber),
                    accountNumber);
        } catch (Exception e) {
            log.error("Error sending payment completed notification: {} ", e.getMessage());
        }
    }

    @KafkaListener(topics = "payment.failed")
    public void consumePaymentFailedEvent(@Payload Map<String, Object> payload) {
        try {
            String paymentId = payload.get("paymentId").toString();
            String referenceNumber = payload.get("referenceNumber").toString();
            String accountNumber = payload.get("accountNumber").toString();
            String amount = payload.get("amount").toString();
            String currency = payload.get("currency").toString().toUpperCase();
            String reason = payload.get("reason").toString();
            log.info("Payment failed - paymentId: {}", paymentId);

            sendAlert("PAYMENT FAILED",
                    String.format("Your payment of %s %s to account %s failed. Reason: %s. Reference: %s. "
                                    + "No money was added to your account.", amount, currency, accountNumber, reason,
                            referenceNumber),
                    accountNumber);
        } catch (Exception e) {
            log.error("Error sending payment failed notification: {} ", e.getMessage());
        }
    }

    @KafkaListener(topics = "payment.refunded")
    public void consumePaymentRefundedEvent(@Payload Map<String, Object> payload) {
        try {
            String paymentId = payload.get("paymentId").toString();
            String referenceNumber = payload.get("referenceNumber").toString();
            String accountNumber = payload.get("accountNumber").toString();
            String amount = payload.get("amount").toString();
            String currency = payload.get("currency").toString().toUpperCase();
            String reason = payload.get("reason").toString();
            log.info("Payment refunded - paymentId: {}", paymentId);

            sendAlert("PAYMENT REFUNDED",
                    String.format("Your payment of %s %s for account %s was refunded to your card. Reason: %s. "
                                    + "Reference: %s. It can take a few days to appear on your statement.",
                            amount, currency, accountNumber, reason, referenceNumber),
                    accountNumber);
        } catch (Exception e) {
            log.error("Error sending payment refunded notification: {} ", e.getMessage());
        }
    }

    private void sendAlert(String subject, String message, String accountNumber) {
        log.info("------------------------------------------------------------");
        log.info("Account: {}", accountNumber);
        log.info("Subject: {}", subject);
        log.info("Message: {}", message);
        log.info("------------------------------------------------------------");

    }
}
