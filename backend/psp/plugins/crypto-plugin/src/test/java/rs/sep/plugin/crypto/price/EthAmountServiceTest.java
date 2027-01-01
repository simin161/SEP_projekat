package rs.sep.plugin.crypto.price;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class EthAmountServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-31T12:00:00Z");

    private final EthPriceClient ethPriceClient = mock(EthPriceClient.class);
    private final RsdRateClient rsdRateClient = mock(RsdRateClient.class);
    private final Clock clock = mock(Clock.class);
    private final EthAmountService service = new EthAmountService(ethPriceClient, rsdRateClient, clock);

    @BeforeEach
    void setUp() {
        given(clock.instant()).willReturn(NOW);
        given(rsdRateClient.rsdPerEur()).willReturn(new BigDecimal("117.786"));
        priceUpdatedAt(NOW.minusSeconds(30));
    }

    private void priceUpdatedAt(Instant updatedAt) {
        given(ethPriceClient.fetch())
                .willReturn(new EthPrice(new BigDecimal("1267.77"), new BigDecimal("1352.20"), updatedAt));
    }

    private BigInteger wei(String amount, String currency) {
        return service.quote(new BigDecimal(amount), currency).wei();
    }

    @Test
    void convertsRsdThroughEur() {
        EthQuote quote = service.quote(new BigDecimal("100.00"), "RSD");

        assertThat(quote.wei()).isEqualTo(new BigInteger("670000000000000"));
        assertThat(quote.ethPrice()).isEqualTo(new BigDecimal("149325.55722000"));
    }

    @Test
    void convertsEur() {
        assertThat(wei("2.50", "EUR")).isEqualTo(new BigInteger("1972000000000000"));
        verifyNoInteractions(rsdRateClient);
    }

    @Test
    void convertsUsd() {
        assertThat(wei("10.00", "USD")).isEqualTo(new BigInteger("7396000000000000"));
    }

    @Test
    void exactAmountIsNotRoundedUp() {
        assertThat(wei("1267.77", "EUR")).isEqualTo(new BigInteger("1000000000000000000"));
    }

    @Test
    void stalePriceIsRejected() {
        priceUpdatedAt(NOW.minus(Duration.ofMinutes(11)));

        assertThatThrownBy(() -> wei("100.00", "RSD")).isInstanceOf(PriceUnavailableException.class);
    }

    @Test
    void secondQuoteWithinMinuteUsesCache() {
        wei("100.00", "RSD");
        given(clock.instant()).willReturn(NOW.plusSeconds(59));
        wei("100.00", "RSD");

        verify(ethPriceClient, times(1)).fetch();
        verify(rsdRateClient, times(1)).rsdPerEur();
    }

    @Test
    void priceIsLoadedAgainAfterMinute() {
        wei("2.50", "EUR");
        given(clock.instant()).willReturn(NOW.plusSeconds(60));
        wei("2.50", "EUR");

        verify(ethPriceClient, times(2)).fetch();
    }

    @Test
    void oldPriceIsNotUsedWhenSourceFails() {
        wei("2.50", "EUR");
        given(clock.instant()).willReturn(NOW.plusSeconds(60));
        given(ethPriceClient.fetch()).willThrow(new PriceUnavailableException("ETH price is not available"));

        assertThatThrownBy(() -> wei("2.50", "EUR")).isInstanceOf(PriceUnavailableException.class);
    }

    @Test
    void unsupportedCurrencyIsRejected() {
        assertThatThrownBy(() -> wei("100.00", "GBP")).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(ethPriceClient);
    }
}
