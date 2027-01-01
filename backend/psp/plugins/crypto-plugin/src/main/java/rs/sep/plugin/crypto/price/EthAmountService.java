package rs.sep.plugin.crypto.price;

import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;

@Service
public class EthAmountService {

    private static final Duration CACHE_TIME = Duration.ofSeconds(60);
    private static final Duration MAX_PRICE_AGE = Duration.ofMinutes(10);
    private static final int ETH_SCALE = 6;
    private static final int WEI_DECIMALS = 18;
    private static final int PRICE_SCALE = 8;

    private final CachedValue<EthPrice> ethPrice;
    private final CachedValue<BigDecimal> rsdPerEur;
    private final Clock clock;

    public EthAmountService(EthPriceClient ethPriceClient, RsdRateClient rsdRateClient, Clock clock) {
        this.ethPrice = new CachedValue<>(ethPriceClient::fetch, CACHE_TIME, clock);
        this.rsdPerEur = new CachedValue<>(rsdRateClient::rsdPerEur, CACHE_TIME, clock);
        this.clock = clock;
    }

    public EthQuote quote(BigDecimal amount, String currency) {
        BigDecimal price = switch (currency) {
            case "EUR" -> freshPrice().eur();
            case "USD" -> freshPrice().usd();
            case "RSD" -> freshPrice().eur().multiply(rsdPerEur.get());
            default -> throw new IllegalArgumentException("Unsupported currency: " + currency);
        };
        BigDecimal ethPriceInCurrency = price.setScale(PRICE_SCALE, RoundingMode.HALF_UP);
        BigDecimal eth = amount.divide(ethPriceInCurrency, ETH_SCALE, RoundingMode.CEILING);
        BigInteger wei = eth.movePointRight(WEI_DECIMALS).toBigIntegerExact();
        return new EthQuote(wei, ethPriceInCurrency);
    }

    private EthPrice freshPrice() {
        EthPrice price = ethPrice.get();
        if (price.updatedAt().plus(MAX_PRICE_AGE).isBefore(clock.instant())) {
            throw new PriceUnavailableException("ETH price is too old");
        }
        return price;
    }
}
