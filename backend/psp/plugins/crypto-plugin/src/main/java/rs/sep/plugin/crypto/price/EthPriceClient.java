package rs.sep.plugin.crypto.price;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.time.Instant;

@Component
public class EthPriceClient {

    static final String URL = "https://api.coingecko.com/api/v3/simple/price"
            + "?ids=ethereum&vs_currencies=eur,usd&include_last_updated_at=true";

    private record Response(Ethereum ethereum) {
    }

    private record Ethereum(BigDecimal eur, BigDecimal usd, @JsonProperty("last_updated_at") Long lastUpdatedAt) {
    }

    private final RestClient restClient;

    public EthPriceClient(RestClient.Builder builder) {
        this.restClient = builder.build();
    }

    public EthPrice fetch() {
        Response response;
        try {
            response = restClient.get().uri(URL).retrieve().body(Response.class);
        } catch (RestClientException e) {
            throw new PriceUnavailableException("ETH price is not available", e);
        }
        if (response == null || response.ethereum() == null || !isComplete(response.ethereum())) {
            throw new PriceUnavailableException("ETH price response is not complete");
        }
        Ethereum ethereum = response.ethereum();
        return new EthPrice(ethereum.eur(), ethereum.usd(), Instant.ofEpochSecond(ethereum.lastUpdatedAt()));
    }

    private static boolean isComplete(Ethereum ethereum) {
        return isPositive(ethereum.eur()) && isPositive(ethereum.usd()) && ethereum.lastUpdatedAt() != null;
    }

    private static boolean isPositive(BigDecimal price) {
        return price != null && price.signum() > 0;
    }
}
