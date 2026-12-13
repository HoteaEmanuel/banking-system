package com.example.payment_service.config;

import com.stripe.StripeClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class StripeConfig {

    @Bean
    public StripeClient stripeClient(@Value("${stripe.secret-key}") String secretKey) {
        if (!secretKey.startsWith("sk_test_")) {
            throw new IllegalStateException(
                    "STRIPE_SECRET_KEY must be a Stripe TEST secret key (sk_test_...). Live keys are refused.");
        }
        return new StripeClient(secretKey);
    }
}
