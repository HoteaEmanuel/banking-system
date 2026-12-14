package com.example.notification_service.contact;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class AccountContactClientTest {
    private MockRestServiceServer server;
    private AccountContactClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://account");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new AccountContactClient(builder.build(), Duration.ofMinutes(5));
    }

    @Test
    void returnsTheHolderAndEmailFromTheInternalEndpoint() {
        server.expect(requestTo("http://account/api/v1/accounts/111/internal/contact")).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"holderName\":\"Alice Johnson\",\"email\":\"alice@example.com\"}", MediaType.APPLICATION_JSON));

        assertThat(client.find("111")).contains(new AccountContact("Alice Johnson", "alice@example.com"));
        server.verify();
    }

    @Test
    void asksOnlyOncePerAccountWithinTheCacheTime() {
        server.expect(once(), requestTo("http://account/api/v1/accounts/111/internal/contact"))
                .andRespond(withSuccess("{\"holderName\":\"A\",\"email\":\"a@b.co\"}", MediaType.APPLICATION_JSON));

        client.find("111");
        client.find("111");

        server.verify(); // a second request would have failed the "once" expectation
    }

    @Test
    void anUnknownAccountIsEmptyAndNotCached() {
        server.expect(requestTo("http://account/api/v1/accounts/999/internal/contact")).andRespond(withStatus(HttpStatus.NOT_FOUND));
        server.expect(requestTo("http://account/api/v1/accounts/999/internal/contact"))
                .andRespond(withSuccess("{\"holderName\":\"New\",\"email\":\"new@b.co\"}", MediaType.APPLICATION_JSON));

        assertThat(client.find("999")).isEmpty();
        assertThat(client.find("999")).isPresent(); // asked again, the account exists now
    }

    @Test
    void anAccountWithoutAnEmailIsEmpty() {
        server.expect(requestTo("http://account/api/v1/accounts/111/internal/contact"))
                .andRespond(withSuccess("{\"holderName\":\"A\",\"email\":\" \"}", MediaType.APPLICATION_JSON));

        assertThat(client.find("111")).isEmpty();
    }

    @Test
    void aServerErrorIsThrownSoTheCallerCanDecideToRetry() {
        server.expect(requestTo("http://account/api/v1/accounts/111/internal/contact")).andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        assertThatThrownBy(() -> client.find("111")).isInstanceOf(RestClientResponseException.class);
    }
}
