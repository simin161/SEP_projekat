package rs.sep.psp.client;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClientException;
import rs.sep.psp.model.Merchant;
import rs.sep.psp.security.MerchantSignature;
import rs.sep.psp.util.EncryptionService;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

class WebhookClientTest {

    private static final String PATH = "/api/psp/webhooks";
    private static final String BODY = "{\"amount\":\"200.00\"}";
    private static final byte[] SECRET_ENC = {1, 2, 3};

    private final Clock clock = Clock.fixed(Instant.parse("2026-12-30T10:00:00Z"), ZoneOffset.UTC);
    private final MerchantSignature signature = new MerchantSignature(clock);
    private final EncryptionService encryptionService = mock(EncryptionService.class);
    private final WebhookClient client = new WebhookClient(signature, encryptionService, clock);
    private final ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor();
    private final CountDownLatch testEnded = new CountDownLatch(1);

    private HttpServer server;
    private Merchant merchant;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(threads);
        server.start();
        merchant = Merchant.builder().apiSecretEnc(SECRET_ENC)
                .webhookUrl("http://localhost:" + server.getAddress().getPort() + PATH).build();
        given(encryptionService.decrypt(SECRET_ENC)).willReturn("merchant-secret");
    }

    @AfterEach
    void tearDown() {
        testEnded.countDown();
        server.stop(0);
        threads.close();
    }

    private void merchantAnswers(int status) {
        server.createContext(PATH, exchange -> {
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
        });
    }

    @Test
    void signatureMatchesSentBody() {
        AtomicBoolean valid = new AtomicBoolean();
        server.createContext(PATH, exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            valid.set(body.equals(BODY) && signature.isValid("merchant-secret", PATH,
                    exchange.getRequestHeaders().getFirst("X-Timestamp"),
                    exchange.getRequestHeaders().getFirst("X-Nonce"),
                    exchange.getRequestHeaders().getFirst("X-Signature"), body));
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });

        client.deliver(merchant, "event-1", BODY);

        assertThat(valid).isTrue();
    }

    @Test
    void serverErrorIsFailure() {
        merchantAnswers(503);

        assertThatThrownBy(() -> client.deliver(merchant, "event-1", BODY)).isInstanceOf(RestClientException.class);
    }

    @Test
    void redirectIsFailure() {
        merchantAnswers(302);

        assertThatThrownBy(() -> client.deliver(merchant, "event-1", BODY)).isInstanceOf(RestClientException.class);
    }

    @Test
    void slowMerchantTimesOut() {
        server.createContext(PATH, exchange -> {
            try {
                testEnded.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            exchange.close();
        });

        assertTimeout(Duration.ofSeconds(8), () ->
                assertThatThrownBy(() -> client.deliver(merchant, "event-1", BODY))
                        .isInstanceOf(RestClientException.class));
    }
}
