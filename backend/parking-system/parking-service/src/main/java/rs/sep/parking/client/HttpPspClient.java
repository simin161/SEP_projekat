package rs.sep.parking.client;

import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;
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

import java.net.URI;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

/**
 * Signed HTTP calls to the PSP. A PSP that is down, slow or failing (5xx) becomes
 * {@link PspUnavailableException}; a 4xx means our request or configuration is wrong and surfaces as an error.
 */
@Component
public class HttpPspClient implements PspClient {

    static final String PAYMENTS_PATH = "/api/v1/payments";
    static final String REFUNDS_PATH = "/api/v1/refunds";

    private final RestClient pspRestClient;
    private final PspClientProperties properties;
    private final HmacSigner signer;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    public HttpPspClient(RestClient pspRestClient, PspClientProperties properties, HmacSigner signer,
                         JsonMapper jsonMapper, Clock clock) {
        if (properties.apiSecret() == null || properties.apiSecret().isBlank()) {
            throw new IllegalStateException("sep.psp-client.api-secret is not set");
        }
        this.pspRestClient = pspRestClient;
        this.properties = properties;
        this.signer = signer;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
    }

    @Override
    public CreatePaymentResponse createPayment(CreatePaymentRequest request) {
        // Serialize once: the exact bytes that are signed are the bytes that are sent.
        byte[] body = jsonMapper.writeValueAsBytes(request);
        long timestamp = clock.instant().getEpochSecond();
        String nonce = UUID.randomUUID().toString();
        String signature = signer.sign(properties.apiSecret(), "POST", PAYMENTS_PATH, timestamp, nonce, body);

        try {
            return pspRestClient.post()
                    .uri(PAYMENTS_PATH)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-Merchant-Id", properties.merchantId())
                    .header("X-Timestamp", Long.toString(timestamp))
                    .header("X-Nonce", nonce)
                    .header("X-Signature", signature)
                    // Same key for the same order: a repeated click gets the PSP's existing payment, not a new one.
                    .header("Idempotency-Key", request.merchantOrderId())
                    .body(body)
                    .retrieve()
                    .onStatus(HttpStatusCode::is5xxServerError, (req, res) -> {
                        throw new PspUnavailableException("PSP answered " + res.getStatusCode().value());
                    })
                    .body(CreatePaymentResponse.class);
        } catch (ResourceAccessException e) {
            throw new PspUnavailableException("PSP is not reachable", e);
        }
    }

    @Override
    public Optional<PaymentStatusResponse> findPayment(String merchantOrderId) {
        // The query is signed together with the path, so the request cannot be changed to ask about another order.
        String target = UriComponentsBuilder.fromPath(PAYMENTS_PATH)
                .queryParam("merchantOrderId", "{merchantOrderId}")
                .encode()
                .buildAndExpand(merchantOrderId)
                .toUriString();
        long timestamp = clock.instant().getEpochSecond();
        String nonce = UUID.randomUUID().toString();
        String signature = signer.sign(properties.apiSecret(), "GET", target, timestamp, nonce, new byte[0]);

        try {
            return Optional.ofNullable(pspRestClient.get()
                    .uri(URI.create(properties.baseUrl() + target))
                    .header("X-Merchant-Id", properties.merchantId())
                    .header("X-Timestamp", Long.toString(timestamp))
                    .header("X-Nonce", nonce)
                    .header("X-Signature", signature)
                    .retrieve()
                    .onStatus(HttpStatusCode::is5xxServerError, (req, res) -> {
                        throw new PspUnavailableException("PSP answered " + res.getStatusCode().value());
                    })
                    .body(PaymentStatusResponse.class));
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        } catch (ResourceAccessException e) {
            throw new PspUnavailableException("PSP is not reachable", e);
        }
    }

    @Override
    public RefundResponse refund(RefundRequest request) {
        byte[] body = jsonMapper.writeValueAsBytes(request);
        long timestamp = clock.instant().getEpochSecond();
        String nonce = UUID.randomUUID().toString();
        String signature = signer.sign(properties.apiSecret(), "POST", REFUNDS_PATH, timestamp, nonce, body);

        try {
            return pspRestClient.post()
                    .uri(REFUNDS_PATH)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-Merchant-Id", properties.merchantId())
                    .header("X-Timestamp", Long.toString(timestamp))
                    .header("X-Nonce", nonce)
                    .header("X-Signature", signature)
                    // Jedna refundacija po placanju; PSP je i bez ovoga idempotentan po paymentId.
                    .header("Idempotency-Key", "refund-" + request.merchantOrderId())
                    .body(body)
                    .retrieve()
                    .onStatus(HttpStatusCode::is5xxServerError, (req, res) -> {
                        throw new PspUnavailableException("PSP answered " + res.getStatusCode().value());
                    })
                    .onStatus(status -> status.value() == 404 || status.value() == 409, (req, res) -> {
                        throw new PspRefundRejectedException("PSP rejected refund: " + res.getStatusCode().value());
                    })
                    .body(RefundResponse.class);
        } catch (ResourceAccessException e) {
            throw new PspUnavailableException("PSP is not reachable", e);
        }
    }
}
