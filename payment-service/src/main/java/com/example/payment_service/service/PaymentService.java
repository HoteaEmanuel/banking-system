package com.example.payment_service.service;

import com.example.common.security.Caller;
import com.example.payment_service.config.AccountOwnershipClient;
import com.example.payment_service.dto.PaymentOrderResponse;
import com.example.payment_service.dto.PaymentRequestDTO;
import com.example.payment_service.entity.Payment;
import com.example.payment_service.entity.PaymentStatus;
import com.example.payment_service.repository.PaymentRepository;
import com.stripe.StripeClient;
import com.stripe.exception.EventDataObjectDeserializationException;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.exception.StripeException;
import com.stripe.model.Event;
import com.stripe.model.EventDataObjectDeserializer;
import com.stripe.model.PaymentIntent;
import com.stripe.model.StripeObject;
import com.stripe.net.RequestOptions;
import com.stripe.net.Webhook;
import com.stripe.param.PaymentIntentCreateParams;
import com.stripe.param.RefundCreateParams;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Map;

@Service
@Slf4j
@RequiredArgsConstructor
public class PaymentService {
    private static final String PAYMENT_COMPLETED_TOPIC = "payment.completed";
    private static final String PAYMENT_FAILED_TOPIC = "payment.failed";
    private static final String PAYMENT_REFUNDED_TOPIC = "payment.refunded";
    private static final String CURRENCY = "eur";
    private static final String REFERENCE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private final PaymentRepository paymentRepository;
    private final AccountOwnershipClient accountOwnershipClient;
    private final StripeClient stripeClient;
    private final SecureRandom secureRandom = new SecureRandom();
    private final KafkaTemplate<String, Object> kafkaTemplate;

    @Value("${stripe.webhook-secret}")
    private String webhookSecret;

    /**
     * Creates a Payment (CREATED), a Stripe PaymentIntent and returns its client secret.
     */
    public PaymentOrderResponse createPaymentOrder(Caller caller, PaymentRequestDTO requestDTO) {
        log.info("Create payment order for account: {} amount {}", requestDTO.getAccountNumber(),
                requestDTO.getAmount());

        // Only the owner may top up an account (404 otherwise). Checked before anything is created or charged.
        accountOwnershipClient.requireOwnedBy(requestDTO.getAccountNumber(), caller.userId());

        long amountInCents = toMinorUnits(requestDTO.getAmount());

        Payment payment = new Payment();
        payment.setUserId(caller.userId());
        payment.setAccountNumber(requestDTO.getAccountNumber());
        payment.setAmount(requestDTO.getAmount());
        payment.setCurrency(CURRENCY);
        payment.setDescription(requestDTO.getDescription());
        payment.setPaymentStatus(PaymentStatus.CREATED);
        payment.setReferenceNumber(generateReferenceNumber());
        payment = paymentRepository.save(payment);

        PaymentIntent intent;
        try {
            PaymentIntentCreateParams params = PaymentIntentCreateParams.builder()
                    .setAmount(amountInCents)
                    .setCurrency(CURRENCY)
                    .setDescription(requestDTO.getDescription())
                    .putMetadata("paymentId", payment.getId())
                    .putMetadata("referenceNumber", payment.getReferenceNumber())
                    .putMetadata("accountNumber", payment.getAccountNumber())
                    .setAutomaticPaymentMethods(
                            PaymentIntentCreateParams.AutomaticPaymentMethods.builder().setEnabled(true).build())
                    .build();

            // Same payment id -> same idempotency key, so a retried request cannot create a second intent
            RequestOptions options = RequestOptions.builder()
                    .setIdempotencyKey("payment-" + payment.getId())
                    .build();

            intent = stripeClient.v1().paymentIntents().create(params, options);
        } catch (StripeException e) {
            log.error("Stripe PaymentIntent creation failed for payment {}: {}", payment.getId(), e.getMessage());
            payment.setPaymentStatus(PaymentStatus.FAILED);
            payment.setFailureReason(e.getMessage());
            paymentRepository.save(payment);
            throw new RuntimeException("Could not create payment: " + e.getMessage(), e);
        }

        payment.setStripePaymentIntentId(intent.getId());
        payment.setPaymentStatus(PaymentStatus.PENDING);
        paymentRepository.save(payment);
        log.info("Payment {} created with PaymentIntent {}", payment.getId(), intent.getId());

        return new PaymentOrderResponse(payment.getId(), payment.getReferenceNumber(), intent.getClientSecret(),
                payment.getAmount(), payment.getCurrency(), payment.getPaymentStatus().name());
    }

    /**
     * Friendly, sortable reference such as PAY-MJ3K9X2A-7QF2:
     * current time in millis (base 36, so it sorts by creation time) + 4 random characters so that two
     * payments created in the same millisecond still differ. The unique column constraint is the final guard.
     */
    private String generateReferenceNumber() {
        String reference;
        do {
            StringBuilder suffix = new StringBuilder(4);
            for (int i = 0; i < 4; i++) {
                suffix.append(REFERENCE_ALPHABET.charAt(secureRandom.nextInt(REFERENCE_ALPHABET.length())));
            }
            reference = "PAY-" + Long.toString(System.currentTimeMillis(), 36).toUpperCase() + "-" + suffix;
        } while (paymentRepository.existsByReferenceNumber(reference));
        return reference;
    }

    /**
     * Stripe wants the smallest currency unit (cents for EUR). Rejects more than 2 decimals
     * instead of silently rounding money.
     */
    private long toMinorUnits(BigDecimal amount) {
        try {
            return amount.movePointRight(2).longValueExact();
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("Amount must have at most 2 decimal places");
        }
    }


    /**
     * Entry point for Stripe webhooks.
     *
     * @param payload   the RAW request body - the signature is computed over the exact bytes
     * @param signature the Stripe-Signature header
     * @throws SignatureVerificationException if the request was not sent by Stripe (or was tampered with)
     */

    @Transactional
    public void handleStripeWebhook(String payload, String signature) throws SignatureVerificationException {
        // Verifies the signature, then parses the body into a typed Event
        Event event = Webhook.constructEvent(payload, signature, webhookSecret);

        switch (event.getType()) {
            case "payment_intent.succeeded" -> handlePaymentCaptured(extractPaymentIntent(event).getId());
            case "payment_intent.payment_failed" -> {
                PaymentIntent intent = extractPaymentIntent(event);
                String reason = intent.getLastPaymentError() != null
                        ? intent.getLastPaymentError().getMessage() : null;
                handlePaymentFailed(intent.getId(), reason);
            }
            default -> log.debug("Ignoring Stripe event type {}", event.getType());
        }
    }

    /**
     * event -> data -> object is the PaymentIntent. The SDK does the unwrapping.
     */
    private PaymentIntent extractPaymentIntent(Event event) {
        EventDataObjectDeserializer deserializer = event.getDataObjectDeserializer();
        StripeObject object = deserializer.getObject().orElse(null);
        if (object == null) {
            try {
                object = deserializer.deserializeUnsafe();
            } catch (EventDataObjectDeserializationException e) {
                throw new IllegalStateException("Cannot read Stripe event " + event.getId(), e);
            }
        }
        if (object instanceof PaymentIntent intent) {
            return intent;
        }
        throw new IllegalStateException("Event " + event.getId() + " does not contain a PaymentIntent");
    }



    /**
     * Stripe reported payment_intent.succeeded.
     *
     * @param paymentIntentId the {@code pi_...} id from the webhook. It is the same id we saved on the
     *                        Payment in createPaymentOrder, so it is the lookup key and is never overwritten.
     */
    private void handlePaymentCaptured(String paymentIntentId) {
        Payment payment = paymentRepository.findByStripePaymentIntentId(paymentIntentId).orElse(null);
        if (payment == null) {
            log.warn("Ignoring payment_intent.succeeded for unknown PaymentIntent {}", paymentIntentId);
            return;
        }

        if (payment.getPaymentStatus() == PaymentStatus.COMPLETED) {
            log.info("Payment {} already completed - ignoring duplicate webhook", payment.getId());
            return;
        }
        payment.setPaymentStatus(PaymentStatus.COMPLETED);

        Map<String, Object> event = new HashMap<>();
        event.put("paymentId", payment.getId());
        event.put("referenceNumber", payment.getReferenceNumber());
        event.put("accountNumber", payment.getAccountNumber());
        event.put("amount", payment.getAmount());
        event.put("currency", payment.getCurrency());

        event.put("stripeIntentId", paymentIntentId);

        kafkaTemplate.send(PAYMENT_COMPLETED_TOPIC, payment.getId(), event);
        log.info("Payment {} ({}) completed - payment.completed published", payment.getId(),
                payment.getReferenceNumber());
    }

    /**
     * Stripe reported payment_intent.payment_failed (a payment attempt was declined / abandoned).
     *
     * @param paymentIntentId the {@code pi_...} id, same lookup key as in handlePaymentCaptured
     * @param reason          Stripe's failure message (last payment error), may be null
     */
    private void handlePaymentFailed(String paymentIntentId, String reason) {
        Payment payment = paymentRepository.findByStripePaymentIntentId(paymentIntentId).orElse(null);
        if (payment == null) {
            log.warn("Ignoring payment_intent.payment_failed for unknown PaymentIntent {}", paymentIntentId);
            return;
        }

        if (payment.getPaymentStatus() != PaymentStatus.PENDING) {
            log.info("Payment {} not PENDING - ignoring failure webhook", payment.getId());
            return;
        }
        String failureReason = reason != null ? reason : "Payment failed";
        payment.setPaymentStatus(PaymentStatus.FAILED);
        payment.setFailureReason(failureReason);

        Map<String, Object> event = new HashMap<>();
        event.put("paymentId", payment.getId());
        event.put("referenceNumber", payment.getReferenceNumber());
        event.put("accountNumber", payment.getAccountNumber());
        event.put("amount", payment.getAmount());
        event.put("currency", payment.getCurrency());
        event.put("reason", failureReason);

        kafkaTemplate.send(PAYMENT_FAILED_TOPIC, payment.getId(), event);
        log.warn("Payment {} ({}) failed: {} - payment.failed published", payment.getId(),
                payment.getReferenceNumber(), failureReason);
    }

    /**
     * Refunds a COMPLETED payment in Stripe because the money could not be credited to the account.
     * Safe to call more than once: a payment that is already REFUNDED is skipped, and Stripe gets an
     * idempotency key per payment so a retry after a failure can never refund twice.
     *
     * @throws RuntimeException on a temporary Stripe error, so the Kafka message is retried
     */
    @Transactional
    public void refundPayment(String paymentId, String reason) {
        Payment payment = paymentRepository.findById(paymentId).orElse(null);
        if (payment == null) {
            log.warn("Cannot refund unknown payment {}", paymentId);
            return;
        }
        if (payment.getPaymentStatus() == PaymentStatus.REFUNDED) {
            log.info("Payment {} already refunded - ignoring duplicate event", paymentId);
            return;
        }
        if (payment.getPaymentStatus() != PaymentStatus.COMPLETED) {
            log.warn("Payment {} is {} - only COMPLETED payments can be refunded", paymentId,
                    payment.getPaymentStatus());
            return;
        }

        try {
            RefundCreateParams params = RefundCreateParams.builder()
                    .setPaymentIntent(payment.getStripePaymentIntentId())
                    .putMetadata("paymentId", payment.getId())
                    .putMetadata("reason", reason)
                    .build();
            RequestOptions options = RequestOptions.builder()
                    .setIdempotencyKey("refund-" + payment.getId())
                    .build();
            stripeClient.v1().refunds().create(params, options);
        } catch (StripeException e) {
            if (!"charge_already_refunded".equals(e.getCode())) {
                log.error("Stripe refund failed for payment {}: {}", paymentId, e.getMessage());
                throw new RuntimeException("Could not refund payment " + paymentId, e);
            }
            log.info("Stripe reports payment {} was already refunded", paymentId);
        }

        payment.setPaymentStatus(PaymentStatus.REFUNDED);
        payment.setFailureReason(reason);
        paymentRepository.save(payment);

        Map<String, Object> event = new HashMap<>();
        event.put("paymentId", payment.getId());
        event.put("referenceNumber", payment.getReferenceNumber());
        event.put("accountNumber", payment.getAccountNumber());
        event.put("amount", payment.getAmount());
        event.put("currency", payment.getCurrency());
        event.put("reason", reason);
        kafkaTemplate.send(PAYMENT_REFUNDED_TOPIC, payment.getId(), event);
        log.info("Payment {} ({}) refunded in Stripe - payment.refunded published", payment.getId(),
                payment.getReferenceNumber());
    }
}
