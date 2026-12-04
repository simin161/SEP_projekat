package rs.sep.bank.fx;

import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import rs.sep.bank.dto.ExchangeRateDTO;
import rs.sep.bank.exception.PaymentException;

import java.math.BigDecimal;

@Component
public class ExchangeRateClient {

    private static final String URL = "https://kurs.resenje.org/api/v1/currencies/{currency}/rates/today";

    private final RestClient restClient = RestClient.create();

    public BigDecimal rateToRsd(String currency) {
        try {
            ExchangeRateDTO rate = restClient.get()
                    .uri(URL, currency.toLowerCase())
                    .retrieve()
                    .body(ExchangeRateDTO.class);
            if (rate == null || rate.exchangeMiddle() == null) {
                throw new PaymentException("Exchange rate unavailable for " + currency);
            }
            return rate.exchangeMiddle();
        } catch (RestClientException ex) {
            throw new PaymentException("Exchange rate unavailable for " + currency);
        }
    }
}