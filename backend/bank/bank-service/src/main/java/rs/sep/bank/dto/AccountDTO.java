package rs.sep.bank.dto;

import java.math.BigDecimal;

public record AccountDTO(
        String accountNumber,
        BigDecimal available,
        BigDecimal reserved,
        String currency
) {
}