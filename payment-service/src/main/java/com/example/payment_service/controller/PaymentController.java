package com.example.payment_service.controller;

import com.example.common.security.Caller;
import com.example.payment_service.dto.PaymentOrderResponse;
import com.example.payment_service.dto.PaymentRequestDTO;
import com.example.payment_service.service.PaymentService;
import com.stripe.exception.SignatureVerificationException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Payments", description = "Stripe top-up payments")
@RestController
@RequestMapping("/api/v1/payments")
@Slf4j
@RequiredArgsConstructor
public class PaymentController {
    private final PaymentService paymentService;

    /**
     * Create a payment (account top-up).
     */
    @Operation(summary = "Create a payment order",
            description = "Creates a Payment and a Stripe PaymentIntent; returns the clientSecret used to confirm the payment (Stripe.js or Stripe CLI).")
    @PostMapping("/create-order")
    public ResponseEntity<PaymentOrderResponse> createPayment(Caller caller, @Valid @RequestBody PaymentRequestDTO requestDTO) {
        return ResponseEntity.status(HttpStatus.CREATED).body(this.paymentService.createPaymentOrder(caller, requestDTO));
    }

    /**
     * Get a payment, e.g. for the UI to check the status after confirming with Stripe.js.
     * TODO: look the payment up by id.
     */
    @Operation(summary = "Get a payment by id", description = "Not implemented yet - returns 501.")
    @GetMapping("/{paymentId}")
    public ResponseEntity<PaymentOrderResponse> getPayment(@PathVariable String paymentId) {
        return ResponseEntity.status(HttpStatus.NOT_IMPLEMENTED).build();
    }

    /**
     * Stripe webhook - called by Stripe (server-to-server), not by the UI.
     * Needs the RAW request body (as a String) to verify the Stripe-Signature header.
     * The service verifies the signature; 400 if it is invalid, 200 once the event was handled.
     */
    @Operation(summary = "Stripe webhook",
            description = "Called by Stripe only. Requires a valid Stripe-Signature header, so it cannot be tried from Swagger UI; use the Stripe CLI listener.")
    @PostMapping("/webhook")
    public ResponseEntity<String> handleStripeWebhook(@RequestBody String payload,
                                                      @RequestHeader("Stripe-Signature") String signature) {
        try {
            paymentService.handleStripeWebhook(payload, signature);
            return ResponseEntity.ok("OK");
        } catch (SignatureVerificationException e) {
            log.warn("Rejected webhook with invalid Stripe signature");
            return ResponseEntity.badRequest().body("Invalid signature");
        }
    }
}
