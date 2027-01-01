package rs.sep.plugin.crypto.price;

import java.math.BigDecimal;
import java.time.Instant;

public record EthPrice(BigDecimal eur, BigDecimal usd, Instant updatedAt) {
}
