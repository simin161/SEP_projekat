package rs.sep.parking.client;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import rs.sep.parking.common.components.HmacSigner;
import rs.sep.parking.config.PspClientProperties;
import rs.sep.parking.dto.psp.CreatePaymentRequest;
import rs.sep.parking.dto.psp.CreatePaymentResponse;
import rs.sep.parking.dto.psp.PaymentStatusResponse;
import rs.sep.parking.dto.psp.RefundRequest;
import rs.sep.parking.dto.psp.RefundResponse;
import rs.sep.parking.exceptions.PspRefundRejectedException;
import rs.sep.parking.exceptions.PspUnavailableException;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

/** The HTTP side of the PSP call, against a fake PSP (MockRestServiceServer) and a fixed clock. */
class HttpPspClientTest {

    private static final Instant NOW = Instant.parse("2026-11-24T19:30:00Z");
    private static final String URL = "http://psp.test/api/v1/payments";
    private static final PspClientProperties PROPERTIES =
            new PspClientProperties("http://psp.test", "parking-test", "test-secret", "webhook-secret");
    private static final String CREATED_BODY = """
            {"paymentId":"p-1","checkoutUrl":"https://psp.test/checkout/p-1","expiresAt":"2026-11-24T19:45:00Z"}""";

    private final HmacSigner signer = new HmacSigner();

    private MockRestServiceServer psp;
    private HttpPspClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(PROPERTIES.baseUrl());
        psp = MockRestServiceServer.bindTo(builder).build();
        client = new HttpPspClient(builder.build(), PROPERTIES, signer, JsonMapper.builder().build(),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void blankApiSecretStopsStartup() {
        PspClientProperties blank = new PspClientProperties("http://psp.test", "parking-test", "", "");

        assertThatThrownBy(() -> new HttpPspClient(RestClient.create(), blank, signer, JsonMapper.builder().build(),
                Clock.fixed(NOW, ZoneOffset.UTC))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void sendsSignedRequestWithAllHeadersAndParsesResponse() {
        psp.expect(requestTo(URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Content-Type", MediaType.APPLICATION_JSON_VALUE))
                .andExpect(header("X-Merchant-Id", "parking-test"))
                .andExpect(header("X-Timestamp", "1795548600"))          // 2026-11-24T19:30:00Z in seconds
                .andExpect(header("Idempotency-Key", "o-1"))
                .andExpect(content().string("""
                        {"merchantOrderId":"o-1","amount":"100.00","currency":"RSD","merchantTimestamp":"2026-11-24T19:00:00Z"}"""))
                .andExpect(request -> {
                    // The signature must be valid for the exact bytes that were sent.
                    MockClientHttpRequest sent = (MockClientHttpRequest) request;
                    String expected = signer.sign("test-secret", "POST", "/api/v1/payments", 1795548600L,
                            sent.getHeaders().getFirst("X-Nonce"), sent.getBodyAsBytes());
                    assertThat(sent.getHeaders().getFirst("X-Signature")).isEqualTo(expected);
                })
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON).body(CREATED_BODY));

        CreatePaymentResponse response = client.createPayment(request("o-1", "100.00"));

        assertThat(response.paymentId()).isEqualTo("p-1");
        assertThat(response.checkoutUrl()).isEqualTo("https://psp.test/checkout/p-1");
        assertThat(response.expiresAt()).isEqualTo(Instant.parse("2026-11-24T19:45:00Z"));
        psp.verify();
    }

    @Test
    void everyRequestGetsAFreshNonce() {
        List<String> nonces = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            psp.expect(requestTo(URL))
                    .andExpect(request -> nonces.add(request.getHeaders().getFirst("X-Nonce")))
                    .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON).body(CREATED_BODY));
        }

        client.createPayment(request("o-1", "100.00"));
        client.createPayment(request("o-1", "100.00"));

        assertThat(nonces).hasSize(2).doesNotHaveDuplicates().allSatisfy(n -> assertThat(n).hasSize(36));
    }

    @Test
    void repeatedRequestForSameOrderUsesSameIdempotencyKey() {
        for (int i = 0; i < 2; i++) {
            psp.expect(requestTo(URL))
                    .andExpect(header("Idempotency-Key", "o-1"))
                    .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON).body(CREATED_BODY));
        }

        client.createPayment(request("o-1", "100.00"));
        client.createPayment(request("o-1", "100.00"));

        psp.verify();
    }

    @Test
    void serverErrorMeansUnavailable() {
        psp.expect(requestTo(URL)).andRespond(withServerError());

        assertThatThrownBy(() -> client.createPayment(request("o-1", "100.00")))
                .isInstanceOf(PspUnavailableException.class)
                .hasMessage("PSP answered 500");
    }

    @Test
    void serviceUnavailableMeansUnavailable() {
        psp.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        assertThatThrownBy(() -> client.createPayment(request("o-1", "100.00")))
                .isInstanceOf(PspUnavailableException.class);
    }

    @Test
    void unreachablePspMeansUnavailable() {
        psp.expect(requestTo(URL)).andRespond(withException(new IOException("Connection refused")));

        assertThatThrownBy(() -> client.createPayment(request("o-1", "100.00")))
                .isInstanceOf(PspUnavailableException.class)
                .hasMessage("PSP is not reachable");
    }

    @Test
    void rejectedRequestIsNotTreatedAsPspOutage() {
        // 4xx = our request or configuration is wrong (bad signature, unknown merchant); retrying will not help.
        psp.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> client.createPayment(request("o-1", "100.00")))
                .isInstanceOf(HttpClientErrorException.class)
                .isNotInstanceOf(PspUnavailableException.class);
    }

    private static CreatePaymentRequest request(String merchantOrderId, String amount) {
        return new CreatePaymentRequest(merchantOrderId, amount, "RSD", Instant.parse("2026-11-24T19:00:00Z"));
    }

    // --- refund ---

    private static final String REFUND_URL = "http://psp.test/api/v1/refunds";

    @Test
    void refundSendsSignedRequestAndParsesResponse() {
        psp.expect(requestTo(REFUND_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Merchant-Id", "parking-test"))
                .andExpect(content().string("""
                        {"paymentId":"p-1","merchantOrderId":"o-1"}"""))
                .andExpect(request -> {
                    MockClientHttpRequest sent = (MockClientHttpRequest) request;
                    String expected = signer.sign("test-secret", "POST", "/api/v1/refunds", 1795548600L,
                            sent.getHeaders().getFirst("X-Nonce"), sent.getBodyAsBytes());
                    assertThat(sent.getHeaders().getFirst("X-Signature")).isEqualTo(expected);
                })
                .andRespond(withStatus(HttpStatus.OK).contentType(MediaType.APPLICATION_JSON).body("""
                        {"refundId":"r-1","paymentId":"p-1","merchantOrderId":"o-1","status":"SUCCEEDED",
                         "amount":100.00,"currency":"RSD","refundedAt":"2026-11-24T19:30:00Z"}"""));

        RefundResponse response = client.refund(new RefundRequest("p-1", "o-1"));

        assertThat(response.status()).isEqualTo("SUCCEEDED");
        assertThat(response.refundId()).isEqualTo("r-1");
        psp.verify();
    }

    @Test
    void refundRejectedByPspIsReportedAsRejected() {
        psp.expect(requestTo(REFUND_URL)).andRespond(withStatus(HttpStatus.CONFLICT));

        assertThatThrownBy(() -> client.refund(new RefundRequest("p-1", "o-1")))
                .isInstanceOf(PspRefundRejectedException.class);
    }

    @Test
    void refundWithPspDownIsUnavailable() {
        psp.expect(requestTo(REFUND_URL)).andRespond(withStatus(HttpStatus.BAD_GATEWAY));

        assertThatThrownBy(() -> client.refund(new RefundRequest("p-1", "o-1")))
                .isInstanceOf(PspUnavailableException.class);
    }

    // --- payment status ---

    private static final String STATUS_URL = "http://psp.test/api/v1/payments?merchantOrderId=o-1";

    @Test
    void findPaymentSendsSignedGetAndParsesResponse() {
        psp.expect(requestTo(STATUS_URL))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Merchant-Id", "parking-test"))
                .andExpect(header("X-Timestamp", "1795548600"))
                .andExpect(request -> {
                    // The query is part of the signature, so nobody can ask about another order with it.
                    String expected = signer.sign("test-secret", "GET", "/api/v1/payments?merchantOrderId=o-1",
                            1795548600L, request.getHeaders().getFirst("X-Nonce"), new byte[0]);
                    assertThat(request.getHeaders().getFirst("X-Signature")).isEqualTo(expected);
                })
                .andRespond(withStatus(HttpStatus.OK).contentType(MediaType.APPLICATION_JSON).body("""
                        {"paymentId":"p-1","merchantOrderId":"o-1","status":"SUCCEEDED","amount":"100.00",
                         "currency":"RSD","globalTransactionId":"GTX-1","expiresAt":"2026-11-24T19:45:00Z"}"""));

        assertThat(client.findPayment("o-1")).contains(new PaymentStatusResponse("p-1", "o-1", "SUCCEEDED",
                new BigDecimal("100.00"), "RSD", "GTX-1", Instant.parse("2026-11-24T19:45:00Z")));
        psp.verify();
    }

    @Test
    void paymentUnknownToPspIsEmpty() {
        psp.expect(requestTo(STATUS_URL)).andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThat(client.findPayment("o-1")).isEmpty();
    }

    @Test
    void findPaymentWithPspErrorIsUnavailable() {
        psp.expect(requestTo(STATUS_URL)).andRespond(withServerError());

        assertThatThrownBy(() -> client.findPayment("o-1")).isInstanceOf(PspUnavailableException.class);
    }

    @Test
    void findPaymentWithPspDownIsUnavailable() {
        psp.expect(requestTo(STATUS_URL)).andRespond(withException(new IOException("Connection refused")));

        assertThatThrownBy(() -> client.findPayment("o-1")).isInstanceOf(PspUnavailableException.class);
    }
}
