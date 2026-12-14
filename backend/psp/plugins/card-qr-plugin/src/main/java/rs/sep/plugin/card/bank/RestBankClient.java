package rs.sep.plugin.card.bank;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import rs.sep.plugin.card.security.HmacSigner;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;

/**
 * Pozivi ka banci sa HMAC potpisom (docs/student2/banka-api-za-plugin.md, sekcija 2).
 * Telo se prvo serijalizuje u String, taj String se potpise i bas on se posalje.
 */
@Component
@EnableConfigurationProperties(BankProperties.class)
public class RestBankClient implements BankClient {

    static final String CREATE_FORM_PATH = "/api/psp/payment-forms";
    static final String STATUS_PATH = "/api/psp/payment-forms/status";
    static final String REFUND_PATH = "/api/psp/refunds";

    private final RestClient restClient;
    private final HmacSigner signer;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    public RestBankClient(RestClient.Builder builder, BankProperties properties, JsonMapper jsonMapper, Clock clock) {
        this.restClient = builder.baseUrl(properties.baseUrl()).build();
        this.signer = new HmacSigner(properties.apiSecret());
        this.jsonMapper = jsonMapper;
        this.clock = clock;
    }

    @Override
    public BankCreateFormResponse createForm(BankCreateFormRequest request) {
        return signedPost(CREATE_FORM_PATH, jsonMapper.writeValueAsString(request), BankCreateFormResponse.class);
    }

    @Override
    public BankPaymentResult status(String merchantId, long stan, Instant pspTimestamp) {
        String body = jsonMapper.writeValueAsString(new StatusRequest(merchantId, stan, pspTimestamp));
        return signedPost(STATUS_PATH, body, BankPaymentResult.class);
    }

    @Override
    public BankRefundResult refund(String merchantId, long stan, Instant pspTimestamp) {
        // Isto telo kao za status: banka nalazi placanje po MERCHANT_ID + STAN + PSP_TIMESTAMP.
        String body = jsonMapper.writeValueAsString(new StatusRequest(merchantId, stan, pspTimestamp));
        return signedPost(REFUND_PATH, body, BankRefundResult.class);
    }

    private <T> T signedPost(String path, String body, Class<T> responseType) {
        String timestamp = String.valueOf(clock.instant().getEpochSecond());
        return restClient.post()
                .uri(path)
                .contentType(MediaType.APPLICATION_JSON)
                .header(HmacSigner.TIMESTAMP_HEADER, timestamp)
                .header(HmacSigner.SIGNATURE_HEADER, signer.signPost(path, timestamp, body))
                .body(body)
                .retrieve()
                .body(responseType);
    }

    /** Telo za POST /api/psp/payment-forms/status (banka-api-za-plugin.md, sekcija 5). */
    record StatusRequest(String merchantId, long stan, Instant pspTimestamp) {
    }
}
