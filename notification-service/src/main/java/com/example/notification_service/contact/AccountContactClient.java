package com.example.notification_service.contact;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Asks account-service (internal endpoint, not reachable through the gateway) for an account's holder name and email.
 * Answers are cached for a few minutes so a burst of events for one account makes one call.
 */
@Component
@Slf4j
public class AccountContactClient {
    private record Cached(AccountContact contact, long expiresAtMillis) {
    }

    private final RestClient http;
    private final long ttlMillis;
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    @Autowired
    public AccountContactClient(@Value("${account.service.url}") String baseUrl,
                                @Value("${notification.contact-cache-ttl:5m}") Duration ttl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(3));
        this.http = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
        this.ttlMillis = ttl.toMillis();
    }

    /** Test seam: a client with a prepared RestClient. */
    AccountContactClient(RestClient http, Duration ttl) {
        this.http = http;
        this.ttlMillis = ttl.toMillis();
    }

    /** Empty when the account is unknown or has no email. Throws when account-service cannot be reached. */
    public Optional<AccountContact> find(String accountNumber) {
        long now = System.currentTimeMillis();
        Cached hit = cache.get(accountNumber);
        if (hit != null && hit.expiresAtMillis() > now) return Optional.ofNullable(hit.contact());

        AccountContact contact;
        try {
            contact = http.get().uri("/api/v1/accounts/{n}/internal/contact", accountNumber).retrieve().body(AccountContact.class);
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 404) {
                log.warn("No account {} to notify", accountNumber);
                return Optional.empty(); // not cached: the account may appear later
            }
            throw e;
        }
        if (contact != null && (contact.email() == null || contact.email().isBlank())) contact = null;
        cache.put(accountNumber, new Cached(contact, now + ttlMillis));
        return Optional.ofNullable(contact);
    }
}
