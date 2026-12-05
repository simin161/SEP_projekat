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
        String body = jsonMapper.writeValueAsString(request);
        String timestamp = String.valueOf(clock.instant().getEpochSecond());

        return restClient.post()
                .uri(CREATE_FORM_PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .header(HmacSigner.TIMESTAMP_HEADER, timestamp)
                .header(HmacSigner.SIGNATURE_HEADER, signer.signPost(CREATE_FORM_PATH, timestamp, body))
                .body(body)
                .retrieve()
                .body(BankCreateFormResponse.class);
    }

    @Override
    public BankPaymentResult status(String merchantId, long stan, Instant pspTimestamp) {
        // Korak 6: POST /api/psp/payment-forms/status, isti potpis kao createForm.
        throw new UnsupportedOperationException("Bank status call is implemented in step 6");
    }
}
