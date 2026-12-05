package rs.sep.parking.dto.psp;

import java.time.Instant;

public record CreatePaymentRequest(String merchantOrderId, String amount, String currency, Instant merchantTimestamp) {
}
