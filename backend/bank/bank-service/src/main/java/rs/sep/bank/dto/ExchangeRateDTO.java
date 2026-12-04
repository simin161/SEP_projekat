package rs.sep.bank.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;

public record ExchangeRateDTO(
        String code,
        @JsonProperty("exchange_middle") BigDecimal exchangeMiddle
) {
}