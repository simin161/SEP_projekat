package rs.sep.plugin.crypto.price;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;

@Component
public class RsdRateClient {

    static final String URL = "https://kurs.resenje.org/api/v1/currencies/eur/rates/today";

    private record Response(@JsonProperty("exchange_middle") BigDecimal exchangeMiddle) {
    }

    private final RestClient restClient;

    public RsdRateClient(RestClient.Builder builder) {
        this.restClient = builder.build();
    }

    public BigDecimal rsdPerEur() {
        Response response;
        try {
            response = restClient.get().uri(URL).retrieve().body(Response.class);
        } catch (RestClientException e) {
            throw new PriceUnavailableException("RSD exchange rate is not available", e);
        }
        if (response == null || response.exchangeMiddle() == null || response.exchangeMiddle().signum() <= 0) {
            throw new PriceUnavailableException("RSD exchange rate response is not complete");
        }
        return response.exchangeMiddle();
    }
}
