package com.example.payment_service.config;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Runs against a tiny real HTTP server standing in for account-service. */
class AccountOwnershipClientTest {
    private HttpServer server;
    private final AtomicReference<String> seenUserId = new AtomicReference<>();
    private final AtomicReference<String> seenRoles = new AtomicReference<>();
    private final AtomicReference<String> seenPath = new AtomicReference<>();

    private AccountOwnershipClient clientAnswering(int status) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            seenUserId.set(exchange.getRequestHeaders().getFirst("X-User-Id"));
            seenRoles.set(exchange.getRequestHeaders().getFirst("X-Roles"));
            seenPath.set(exchange.getRequestURI().getPath());
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
        });
        server.start();
        return new AccountOwnershipClient("http://127.0.0.1:" + server.getAddress().getPort());
    }

    @AfterEach
    void stop() {
        if (server != null) server.stop(0);
    }

    private static void assertStatus(Throwable t, int expected) {
        assertThat(t).isInstanceOf(ResponseStatusException.class);
        assertThat(((ResponseStatusException) t).getStatusCode().value()).isEqualTo(expected);
    }

    @Test
    void ownerGetsAnOkAndOnlyTheUserIdIsSentNeverARole() throws Exception {
        AccountOwnershipClient client = clientAnswering(200);

        assertThatCode(() -> client.requireOwnedBy("111111111111", "alice-id")).doesNotThrowAnyException();

        assertThat(seenUserId.get()).isEqualTo("alice-id");
        assertThat(seenRoles.get()).as("an admin must get no special treatment when money is involved").isNull();
        assertThat(seenPath.get()).isEqualTo("/api/v1/accounts/111111111111");
    }

    @Test
    void notFoundFromAccountServiceMeansNotYourAccount() throws Exception {
        AccountOwnershipClient client = clientAnswering(404);

        assertThatThrownBy(() -> client.requireOwnedBy("111111111111", "bob-id")).satisfies(e -> assertStatus(e, 404));
    }

    @Test
    void aServerErrorIsReportedAsUnavailableNotAsNotFound() throws Exception {
        AccountOwnershipClient client = clientAnswering(500);

        assertThatThrownBy(() -> client.requireOwnedBy("111111111111", "alice-id")).satisfies(e -> assertStatus(e, 503));
    }

    @Test
    void anUnreachableAccountServiceIsReportedAsUnavailable() {
        AccountOwnershipClient client = new AccountOwnershipClient("http://127.0.0.1:1");

        assertThatThrownBy(() -> client.requireOwnedBy("111111111111", "alice-id")).satisfies(e -> assertStatus(e, 503));
    }
}
