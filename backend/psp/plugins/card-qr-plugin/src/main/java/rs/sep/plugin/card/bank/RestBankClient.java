package rs.sep.plugin.card.bank;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Instant;

@Component
@EnableConfigurationProperties(BankProperties.class)
public class RestBankClient implements BankClient {

    private final RestClient restClient;

    public RestBankClient(RestClient.Builder builder, BankProperties properties) {
        this.restClient = builder.baseUrl(properties.baseUrl()).build();
    }

    @Override
    public BankCreateFormResponse createForm(BankCreateFormRequest request) {
        // TODO(student 2): HMAC potpis zahteva kad student 4 objavi zaglavlja (sep.bank.api-secret).
        return restClient.post()
                .uri("/api/psp/payment-forms")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(BankCreateFormResponse.class);
    }

    @Override
    public BankPaymentResult status(String merchantId, long stan, Instant pspTimestamp) {
        // TODO: endpoint za status jos ne postoji u banci (student 4 ga javlja).
        throw new UnsupportedOperationException("Bank status endpoint is not available yet");
    }
}
