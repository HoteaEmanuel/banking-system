package com.example.payment_service.service;

import com.example.common.security.Caller;
import com.example.payment_service.config.AccountOwnershipClient;
import com.example.payment_service.dto.PaymentOrderResponse;
import com.example.payment_service.dto.PaymentRequestDTO;
import com.example.payment_service.entity.Payment;
import com.example.payment_service.entity.PaymentStatus;
import com.example.payment_service.repository.PaymentRepository;
import com.stripe.StripeClient;
import com.stripe.exception.ApiException;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.model.PaymentIntent;
import com.stripe.net.RequestOptions;
import com.stripe.param.PaymentIntentCreateParams;
import com.stripe.param.RefundCreateParams;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Answers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {
    private static final Caller ALICE = new Caller("alice-id", false);
    private static final String ACCOUNT = "111111111111";
    private static final String WEBHOOK_SECRET = "whsec_test_secret";

    @Mock PaymentRepository repository;
    @Mock AccountOwnershipClient ownership;
    @Mock(answer = Answers.RETURNS_DEEP_STUBS) StripeClient stripe;
    @Mock KafkaTemplate<String, Object> kafka;
    PaymentService service;

    @BeforeEach
    void setUp() {
        service = new PaymentService(repository, ownership, stripe, kafka);
        ReflectionTestUtils.setField(service, "webhookSecret", WEBHOOK_SECRET);
    }

    private static PaymentRequestDTO request(String amount) {
        return new PaymentRequestDTO(ACCOUNT, new BigDecimal(amount), "top up");
    }

    private static Payment payment(PaymentStatus status) {
        Payment p = new Payment();
        p.setId("p1");
        p.setUserId("alice-id");
        p.setAccountNumber(ACCOUNT);
        p.setAmount(new BigDecimal("25.50"));
        p.setCurrency("eur");
        p.setReferenceNumber("PAY-ABC-1234");
        p.setStripePaymentIntentId("pi_1");
        p.setPaymentStatus(status);
        return p;
    }

    @Nested
    class CreateOrder {
        private PaymentIntent intent() {
            PaymentIntent intent = new PaymentIntent();
            intent.setId("pi_1");
            intent.setClientSecret("secret_1");
            return intent;
        }

        private void stripeCreatesIntent() throws Exception {
            when(stripe.v1().paymentIntents().create(any(PaymentIntentCreateParams.class), any(RequestOptions.class))).thenReturn(intent());
        }

        private void repositoryAssignsIds() {
            when(repository.save(any(Payment.class))).thenAnswer(i -> {
                Payment p = i.getArgument(0);
                if (p.getId() == null) p.setId("p1");
                return p;
            });
        }

        @Test
        void accountOwnershipIsCheckedFirstAndAForeignAccountStopsEverything() {
            doThrow(new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found")).when(ownership).requireOwnedBy(ACCOUNT, "alice-id");

            assertThatThrownBy(() -> service.createPaymentOrder(ALICE, request("10.00"))).isInstanceOf(ResponseStatusException.class);

            verifyNoInteractions(repository, kafka);
            verify(stripe, never()).v1();
        }

        @Test
        void createsAPaymentOwnedByTheCallerAndReturnsTheClientSecret() throws Exception {
            repositoryAssignsIds();
            stripeCreatesIntent();

            PaymentOrderResponse response = service.createPaymentOrder(ALICE, request("25.50"));

            ArgumentCaptor<Payment> saved = ArgumentCaptor.forClass(Payment.class);
            verify(repository, org.mockito.Mockito.atLeastOnce()).save(saved.capture());
            Payment last = saved.getValue();
            assertThat(last.getUserId()).isEqualTo("alice-id");
            assertThat(last.getAccountNumber()).isEqualTo(ACCOUNT);
            assertThat(last.getStripePaymentIntentId()).isEqualTo("pi_1");
            assertThat(last.getPaymentStatus()).isEqualTo(PaymentStatus.PENDING);
            assertThat(last.getReferenceNumber()).matches("PAY-[0-9A-Z]+-[A-Z2-9]{4}");
            assertThat(response.getClientSecret()).isEqualTo("secret_1");
            assertThat(response.getStatus()).isEqualTo("PENDING");
            assertThat(response.getCurrency()).isEqualTo("eur");
        }

        @Test
        void stripeIsAskedForTheAmountInCentsWithAnIdempotencyKeyPerPayment() throws Exception {
            repositoryAssignsIds();
            stripeCreatesIntent();

            service.createPaymentOrder(ALICE, request("25.50"));

            ArgumentCaptor<PaymentIntentCreateParams> params = ArgumentCaptor.forClass(PaymentIntentCreateParams.class);
            ArgumentCaptor<RequestOptions> options = ArgumentCaptor.forClass(RequestOptions.class);
            verify(stripe.v1().paymentIntents()).create(params.capture(), options.capture());
            assertThat(params.getValue().getAmount()).isEqualTo(2550L);
            assertThat(params.getValue().getCurrency()).isEqualTo("eur");
            assertThat(params.getValue().getMetadata()).containsEntry("paymentId", "p1").containsEntry("accountNumber", ACCOUNT);
            assertThat(options.getValue().getIdempotencyKey()).isEqualTo("payment-p1");
        }

        @Test
        void moreThanTwoDecimalsIsRejectedInsteadOfBeingRoundedAndNothingIsCreated() {
            assertThatThrownBy(() -> service.createPaymentOrder(ALICE, request("1.234")))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("2 decimal");

            verifyNoInteractions(repository);
            verify(stripe, never()).v1();
        }

        @Test
        void whenStripeFailsThePaymentIsMarkedFailedWithTheReason() throws Exception {
            repositoryAssignsIds();
            when(stripe.v1().paymentIntents().create(any(PaymentIntentCreateParams.class), any(RequestOptions.class)))
                    .thenThrow(new ApiException("stripe is down", null, null, 500, null));

            assertThatThrownBy(() -> service.createPaymentOrder(ALICE, request("10.00"))).isInstanceOf(RuntimeException.class);

            ArgumentCaptor<Payment> saved = ArgumentCaptor.forClass(Payment.class);
            verify(repository, org.mockito.Mockito.atLeastOnce()).save(saved.capture());
            assertThat(saved.getValue().getPaymentStatus()).isEqualTo(PaymentStatus.FAILED);
            assertThat(saved.getValue().getFailureReason()).contains("stripe is down");
        }
    }

    @Nested
    class Webhook {
        private String signed(String payload) throws Exception {
            long ts = System.currentTimeMillis() / 1000;
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(WEBHOOK_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            String sig = HexFormat.of().formatHex(mac.doFinal((ts + "." + payload).getBytes(StandardCharsets.UTF_8)));
            return "t=" + ts + ",v1=" + sig;
        }

        private String event(String type, String intentFields) {
            return "{\"id\":\"evt_1\",\"object\":\"event\",\"api_version\":\"2020-08-27\",\"type\":\"" + type + "\",\"data\":{\"object\":{\"id\":\"pi_1\",\"object\":\"payment_intent\""
                    + intentFields + "}}}";
        }

        private void handle(String payload) throws Exception {
            service.handleStripeWebhook(payload, signed(payload));
        }

        @Test
        void aRequestWithoutAValidStripeSignatureIsRejectedBeforeAnythingIsRead() {
            assertThatThrownBy(() -> service.handleStripeWebhook(event("payment_intent.succeeded", ""), "t=1,v1=deadbeef"))
                    .isInstanceOf(SignatureVerificationException.class);

            verifyNoInteractions(repository, kafka);
        }

        @Test
        void aSignatureMadeWithAnotherSecretIsRejected() throws Exception {
            String payload = event("payment_intent.succeeded", "");
            long ts = System.currentTimeMillis() / 1000;
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec("some-other-secret".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            String forged = "t=" + ts + ",v1=" + HexFormat.of().formatHex(mac.doFinal((ts + "." + payload).getBytes(StandardCharsets.UTF_8)));

            assertThatThrownBy(() -> service.handleStripeWebhook(payload, forged)).isInstanceOf(SignatureVerificationException.class);
        }

        @Test
        void succeededCompletesAPendingPaymentAndPublishesIt() throws Exception {
            Payment p = payment(PaymentStatus.PENDING);
            when(repository.findByStripePaymentIntentId("pi_1")).thenReturn(Optional.of(p));

            handle(event("payment_intent.succeeded", ""));

            assertThat(p.getPaymentStatus()).isEqualTo(PaymentStatus.COMPLETED);
            @SuppressWarnings("unchecked") ArgumentCaptor<Map<String, Object>> published = ArgumentCaptor.forClass(Map.class);
            verify(kafka).send(eq("payment.completed"), eq("p1"), published.capture());
            assertThat(published.getValue()).containsEntry("paymentId", "p1").containsEntry("accountNumber", ACCOUNT)
                    .containsEntry("amount", new BigDecimal("25.50")).containsEntry("stripeIntentId", "pi_1");
        }

        @Test
        void aRedeliveredSucceededEventDoesNotPublishASecondCredit() throws Exception {
            when(repository.findByStripePaymentIntentId("pi_1")).thenReturn(Optional.of(payment(PaymentStatus.COMPLETED)));

            handle(event("payment_intent.succeeded", ""));

            verifyNoInteractions(kafka);
        }

        @Test
        void succeededForAnUnknownIntentIsIgnored() throws Exception {
            when(repository.findByStripePaymentIntentId("pi_1")).thenReturn(Optional.empty());

            handle(event("payment_intent.succeeded", ""));

            verifyNoInteractions(kafka);
        }

        @Test
        void failedMarksAPendingPaymentFailedWithStripesReasonAndPublishesIt() throws Exception {
            Payment p = payment(PaymentStatus.PENDING);
            when(repository.findByStripePaymentIntentId("pi_1")).thenReturn(Optional.of(p));

            handle(event("payment_intent.payment_failed", ",\"last_payment_error\":{\"message\":\"Your card was declined.\"}"));

            assertThat(p.getPaymentStatus()).isEqualTo(PaymentStatus.FAILED);
            assertThat(p.getFailureReason()).isEqualTo("Your card was declined.");
            verify(kafka).send(eq("payment.failed"), eq("p1"), any());
        }

        @Test
        void failedWithoutAReasonUsesAGenericOne() throws Exception {
            Payment p = payment(PaymentStatus.PENDING);
            when(repository.findByStripePaymentIntentId("pi_1")).thenReturn(Optional.of(p));

            handle(event("payment_intent.payment_failed", ""));

            assertThat(p.getFailureReason()).isEqualTo("Payment failed");
        }

        @Test
        void aFailureEventCannotUndoACompletedPayment() throws Exception {
            Payment p = payment(PaymentStatus.COMPLETED);
            when(repository.findByStripePaymentIntentId("pi_1")).thenReturn(Optional.of(p));

            handle(event("payment_intent.payment_failed", ""));

            assertThat(p.getPaymentStatus()).isEqualTo(PaymentStatus.COMPLETED);
            verifyNoInteractions(kafka);
        }

        @Test
        void otherEventTypesAreIgnored() throws Exception {
            handle(event("charge.refunded", ""));

            verifyNoInteractions(repository, kafka);
        }
    }

    @Nested
    class Refund {
        @Test
        void completedPaymentIsRefundedInStripeWithAnIdempotencyKeyAndThenMarkedRefunded() throws Exception {
            Payment p = payment(PaymentStatus.COMPLETED);
            when(repository.findById("p1")).thenReturn(Optional.of(p));

            service.refundPayment("p1", "account closed");

            ArgumentCaptor<RefundCreateParams> params = ArgumentCaptor.forClass(RefundCreateParams.class);
            ArgumentCaptor<RequestOptions> options = ArgumentCaptor.forClass(RequestOptions.class);
            verify(stripe.v1().refunds()).create(params.capture(), options.capture());
            assertThat(params.getValue().getPaymentIntent()).isEqualTo("pi_1");
            assertThat(options.getValue().getIdempotencyKey()).isEqualTo("refund-p1");
            assertThat(p.getPaymentStatus()).isEqualTo(PaymentStatus.REFUNDED);
            assertThat(p.getFailureReason()).isEqualTo("account closed");
            verify(repository).save(p);
            verify(kafka).send(eq("payment.refunded"), eq("p1"), any());
        }

        @Test
        void unknownPaymentIsIgnored() {
            when(repository.findById("p9")).thenReturn(Optional.empty());

            service.refundPayment("p9", "x");

            verify(stripe, never()).v1();
            verifyNoInteractions(kafka);
        }

        @Test
        void alreadyRefundedPaymentIsNotRefundedTwice() {
            when(repository.findById("p1")).thenReturn(Optional.of(payment(PaymentStatus.REFUNDED)));

            service.refundPayment("p1", "x");

            verify(stripe, never()).v1();
            verifyNoInteractions(kafka);
        }

        @Test
        void onlyCompletedPaymentsCanBeRefunded() {
            when(repository.findById("p1")).thenReturn(Optional.of(payment(PaymentStatus.PENDING)));

            service.refundPayment("p1", "x");

            verify(stripe, never()).v1();
            verify(repository, never()).save(any());
        }

        @Test
        void stripeSayingTheChargeIsAlreadyRefundedCountsAsSuccess() throws Exception {
            Payment p = payment(PaymentStatus.COMPLETED);
            when(repository.findById("p1")).thenReturn(Optional.of(p));
            when(stripe.v1().refunds().create(any(RefundCreateParams.class), any(RequestOptions.class)))
                    .thenThrow(new ApiException("already refunded", null, "charge_already_refunded", 400, null));

            service.refundPayment("p1", "x");

            assertThat(p.getPaymentStatus()).isEqualTo(PaymentStatus.REFUNDED);
        }

        @Test
        void aTemporaryStripeErrorFailsLoudlyAndLeavesThePaymentCompletedSoTheEventIsRetried() throws Exception {
            Payment p = payment(PaymentStatus.COMPLETED);
            when(repository.findById("p1")).thenReturn(Optional.of(p));
            when(stripe.v1().refunds().create(any(RefundCreateParams.class), any(RequestOptions.class)))
                    .thenThrow(new ApiException("rate limited", null, "rate_limit", 429, null));

            assertThatThrownBy(() -> service.refundPayment("p1", "x")).isInstanceOf(RuntimeException.class);

            assertThat(p.getPaymentStatus()).isEqualTo(PaymentStatus.COMPLETED);
            verify(repository, never()).save(any());
            verifyNoInteractions(kafka);
        }
    }
}
