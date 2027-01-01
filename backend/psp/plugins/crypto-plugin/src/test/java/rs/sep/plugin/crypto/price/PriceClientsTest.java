package rs.sep.plugin.crypto.price;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withTooManyRequests;

class PriceClientsTest {

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final EthPriceClient ethPriceClient = new EthPriceClient(builder);
    private final RsdRateClient rsdRateClient = new RsdRateClient(builder);

    private void answers(String url, String body) {
        server.expect(requestTo(url)).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
    }

    @Test
    void readsEthPrice() {
        answers(EthPriceClient.URL, """
                {"ethereum":{"eur":1498.9,"usd":1580.69,"last_updated_at":1798739514}}""");

        assertThat(ethPriceClient.fetch()).isEqualTo(new EthPrice(new BigDecimal("1498.9"),
                new BigDecimal("1580.69"), Instant.ofEpochSecond(1798739514)));
    }

    @Test
    void readsRsdRate() {
        answers(RsdRateClient.URL, """
                {"code":"EUR","date":"2026-12-31","parity":1,"exchange_buy":117.0812,"exchange_middle":117.4335}""");

        assertThat(rsdRateClient.rsdPerEur()).isEqualTo(new BigDecimal("117.4335"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"ethereum\":{\"usd\":1580.69,\"last_updated_at\":1798739514}}",
            "{\"ethereum\":{\"eur\":0,\"usd\":1580.69,\"last_updated_at\":1798739514}}",
            "{\"ethereum\":{\"eur\":1498.9,\"usd\":1580.69}}",
            "not json"})
    void incompleteEthPriceIsRejected(String body) {
        answers(EthPriceClient.URL, body);

        assertThatThrownBy(ethPriceClient::fetch).isInstanceOf(PriceUnavailableException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"exchange_middle\":0}"})
    void incompleteRsdRateIsRejected(String body) {
        answers(RsdRateClient.URL, body);

        assertThatThrownBy(rsdRateClient::rsdPerEur).isInstanceOf(PriceUnavailableException.class);
    }

    @Test
    void rateLimitMeansNoPrice() {
        server.expect(requestTo(EthPriceClient.URL)).andRespond(withTooManyRequests());

        assertThatThrownBy(ethPriceClient::fetch).isInstanceOf(PriceUnavailableException.class);
    }

    @Test
    void timeoutMeansNoPrice() {
        server.expect(requestTo(RsdRateClient.URL)).andRespond(withException(new IOException("timeout")));

        assertThatThrownBy(rsdRateClient::rsdPerEur).isInstanceOf(PriceUnavailableException.class);
    }
}
