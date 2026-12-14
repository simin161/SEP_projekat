package rs.sep.plugin.card.bank;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import rs.sep.plugin.card.model.PaymentMethod;
import rs.sep.plugin.card.security.HmacSigner;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

/** Lazna banka (MockRestServiceServer): proverava zaglavlja i da potpis odgovara bas poslatom telu. */
class RestBankClientTest {

    private static final String SECRET = "dev-bank-psp-secret-change-me";
    private static final Instant NOW = Instant.parse("2026-12-05T12:00:00Z");

    private MockRestServiceServer bank;
    private RestBankClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        bank = MockRestServiceServer.bindTo(builder).build();
        client = new RestBankClient(builder, new BankProperties("http://bank.test", SECRET),
                JsonMapper.builder().build(), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void refundSendsSignedPaymentKeyAndParsesResult() {
        AtomicReference<String> sentBody = new AtomicReference<>();
        AtomicReference<String> sentSignature = new AtomicReference<>();

        bank.expect(requestTo("http://bank.test/api/psp/refunds"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(request -> {
                    sentBody.set(((MockClientHttpRequest) request).getBodyAsString());
                    sentSignature.set(request.getHeaders().getFirst(HmacSigner.SIGNATURE_HEADER));
                })
                .andRespond(withStatus(HttpStatus.OK).contentType(MediaType.APPLICATION_JSON).body("""
                        {"paymentId":"100052","status":"SUCCEEDED","amount":350.00,"currency":"RSD",
                         "globalTransactionId":"gtid-refund","paymentTransactionId":"gtid-payment",
                         "refundedAt":"2026-12-05T12:00:00Z"}
                        """));

        BankRefundResult result = client.refund("PARKING-001", 17, Instant.parse("2026-12-05T11:59:59.123Z"));

        bank.verify();
        assertThat(sentSignature.get()).isEqualTo(new HmacSigner(SECRET).signPost("/api/psp/refunds",
                String.valueOf(NOW.getEpochSecond()), sentBody.get()));
        assertThat(sentBody.get())
                .contains("\"merchantId\":\"PARKING-001\"")
                .contains("\"stan\":17")
                .contains("\"pspTimestamp\":\"2026-12-05T11:59:59.123Z\"");
        assertThat(result.status()).isEqualTo("SUCCEEDED");
        assertThat(result.amount()).isEqualByComparingTo("350.00");
        assertThat(result.globalTransactionId()).isEqualTo("gtid-refund");
    }

    @Test
    void createFormSendsSignedBodyAndParsesResponse() {
        AtomicReference<String> sentBody = new AtomicReference<>();
        AtomicReference<String> sentSignature = new AtomicReference<>();

        bank.expect(requestTo("http://bank.test/api/psp/payment-forms"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(header(HmacSigner.TIMESTAMP_HEADER, String.valueOf(NOW.getEpochSecond())))
                .andExpect(request -> {
                    sentBody.set(((MockClientHttpRequest) request).getBodyAsString());
                    sentSignature.set(request.getHeaders().getFirst(HmacSigner.SIGNATURE_HEADER));
                })
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON).body("""
                        {"paymentId":"100008","method":"CARD","expiresAt":"2026-12-05T12:15:00Z",
                         "qrText":null,"qrImage":null,"paymentUrl":"http://localhost:8086/pay/card/100008?t=abc"}
                        """));

        BankCreateFormResponse response = client.createForm(new BankCreateFormRequest("PARKING-001",
                new BigDecimal("350.00"), "RSD", 17, Instant.parse("2026-12-05T11:59:59.123Z"),
                PaymentMethod.CARD, "http://localhost:8082/checkout/x/return"));

        bank.verify();
        // Banka racuna potpis nad bajtovima koje je primila: mora da se poklopi sa poslatim zaglavljem.
        String expected = new HmacSigner(SECRET).signPost("/api/psp/payment-forms",
                String.valueOf(NOW.getEpochSecond()), sentBody.get());
        assertThat(sentSignature.get()).isEqualTo(expected);
        assertThat(sentBody.get())
                .contains("\"merchantId\":\"PARKING-001\"")
                .contains("\"amount\":350.00")
                .contains("\"stan\":17")
                .contains("\"pspTimestamp\":\"2026-12-05T11:59:59.123Z\"")
                .contains("\"method\":\"CARD\"")
                .contains("\"returnUrl\":\"http://localhost:8082/checkout/x/return\"");

        assertThat(response.paymentId()).isEqualTo("100008");
        assertThat(response.method()).isEqualTo(PaymentMethod.CARD);
        assertThat(response.expiresAt()).isEqualTo(Instant.parse("2026-12-05T12:15:00Z"));
        assertThat(response.paymentUrl()).startsWith("http://localhost:8086/pay/card/100008");
    }

    @Test
    void statusSendsSignedKeyAndParsesResult() {
        AtomicReference<String> sentBody = new AtomicReference<>();
        AtomicReference<String> sentSignature = new AtomicReference<>();

        bank.expect(requestTo("http://bank.test/api/psp/payment-forms/status"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HmacSigner.TIMESTAMP_HEADER, String.valueOf(NOW.getEpochSecond())))
                .andExpect(request -> {
                    sentBody.set(((MockClientHttpRequest) request).getBodyAsString());
                    sentSignature.set(request.getHeaders().getFirst(HmacSigner.SIGNATURE_HEADER));
                })
                .andRespond(withStatus(HttpStatus.OK).contentType(MediaType.APPLICATION_JSON).body("""
                        {"paymentId":"100007","merchantId":"PARKING-001","stan":17,
                         "pspTimestamp":"2026-12-05T11:59:59.123Z","status":"SUCCEEDED",
                         "globalTransactionId":"07222af3-24f7-4e74-b51a-44de9670463d",
                         "acquirerTimestamp":"2026-12-05T12:03:41.512345Z"}
                        """));

        BankPaymentResult result = client.status("PARKING-001", 17, Instant.parse("2026-12-05T11:59:59.123Z"));

        bank.verify();
        assertThat(sentSignature.get()).isEqualTo(new HmacSigner(SECRET).signPost("/api/psp/payment-forms/status",
                String.valueOf(NOW.getEpochSecond()), sentBody.get()));
        assertThat(sentBody.get()).isEqualTo(
                "{\"merchantId\":\"PARKING-001\",\"stan\":17,\"pspTimestamp\":\"2026-12-05T11:59:59.123Z\"}");
        assertThat(result.status()).isEqualTo("SUCCEEDED");
        assertThat(result.globalTransactionId()).isEqualTo("07222af3-24f7-4e74-b51a-44de9670463d");
        assertThat(result.acquirerTimestamp()).isEqualTo(Instant.parse("2026-12-05T12:03:41.512345Z"));
    }

    @Test
    void statusOfUnknownFormIsNotFound() {
        bank.expect(requestTo("http://bank.test/api/psp/payment-forms/status"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                        .body("{\"status\":404,\"detail\":\"Payment not found\"}"));

        assertThatThrownBy(() -> client.status("PARKING-001", 99, NOW))
                .isInstanceOf(HttpClientErrorException.NotFound.class);
    }

    @Test
    void bankRejectionIsPropagated() {
        bank.expect(requestTo("http://bank.test/api/psp/payment-forms"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                        .body("{\"status\":401,\"detail\":\"Invalid signature\"}"));

        assertThatThrownBy(() -> client.createForm(new BankCreateFormRequest("PARKING-001", BigDecimal.TEN,
                "RSD", 1, NOW, PaymentMethod.IPS_QR, null)))
                .isInstanceOf(HttpClientErrorException.Unauthorized.class);
    }

    @Test
    void missingSecretStopsTheClientFromBeingCreated() {
        assertThatThrownBy(() -> new RestBankClient(RestClient.builder(), new BankProperties("http://bank.test", ""),
                JsonMapper.builder().build(), Clock.systemUTC()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
