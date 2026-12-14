package com.example.payment_service.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;

/**
 * Asks account-service whether an account belongs to a user. account-service answers 200 only for the owner and 404
 * otherwise. Only X-User-Id is sent (no roles), so an admin gets no special treatment when money is involved.
 */
@Component
public class AccountOwnershipClient {
    private final RestClient restClient;

    public AccountOwnershipClient(@Value("${account.service.url}") String accountServiceUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(5));
        this.restClient = RestClient.builder().baseUrl(accountServiceUrl).requestFactory(factory).build();
    }

    /** @throws ResponseStatusException 404 if the account does not exist or is not the user's, 503 if account-service is unreachable */
    public void requireOwnedBy(String accountNumber, String userId) {
        try {
            restClient.get().uri("/api/v1/accounts/{n}", accountNumber)
                    .header("X-User-Id", userId)
                    .retrieve().toBodilessEntity();
        } catch (HttpClientErrorException.NotFound e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found: " + accountNumber);
        } catch (RestClientException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Account service unavailable");
        }
    }
}
