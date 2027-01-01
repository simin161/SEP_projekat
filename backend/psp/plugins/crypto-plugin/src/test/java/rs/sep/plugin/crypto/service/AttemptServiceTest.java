package rs.sep.plugin.crypto.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import rs.sep.plugin.crypto.config.CryptoProperties;
import rs.sep.plugin.crypto.dto.AttemptStatusResponse;
import rs.sep.plugin.crypto.dto.InitiateAttemptRequest;
import rs.sep.plugin.crypto.dto.InitiateAttemptResponse;
import rs.sep.plugin.crypto.model.CryptoPayment;
import rs.sep.plugin.crypto.model.CryptoPaymentStatus;
import rs.sep.plugin.crypto.model.HdWallet;
import rs.sep.plugin.crypto.price.EthAmountService;
import rs.sep.plugin.crypto.price.EthQuote;
import rs.sep.plugin.crypto.price.PriceUnavailableException;
import rs.sep.plugin.crypto.repository.CryptoPaymentRepository;
import rs.sep.plugin.crypto.repository.HdWalletRepository;
import rs.sep.plugin.crypto.wallet.XpubAddressDeriver;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class AttemptServiceTest {

    private static final String XPUB = "xpub6Ce9NcJvTk36xtLSrJLZqE7wtgA5deCeYs7rSQtreh4cj6ByPtrg9sD7V2FNFLPnf8heNP3FGkeV9qwfzvZNSd54JoNXVsXFYSYwHsnJxqP";
    private static final String FIRST_ADDRESS = "0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266";
    private static final String SECOND_ADDRESS = "0x70997970C51812dc3A010C7d01b50e0d17dc79C8";
    private static final UUID ATTEMPT = UUID.fromString("5f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c");
    private static final Instant NOW = Instant.parse("2027-01-01T12:00:00Z");
    private static final Instant PAYMENT_EXPIRES = Instant.parse("2027-01-01T12:15:00Z");
    private static final Instant PAY_UNTIL = Instant.parse("2027-01-01T12:13:00Z");
    private static final BigDecimal AMOUNT = new BigDecimal("100.00");
    private static final BigInteger WEI = new BigInteger("670000000000000");
    private static final BigDecimal ETH_PRICE = new BigDecimal("149325.55722000");

    private CryptoPaymentRepository payments;
    private HdWalletRepository wallets;
    private EthAmountService prices;
    private HdWallet wallet;
    private AttemptService service;

    @BeforeEach
    void setUp() {
        payments = mock(CryptoPaymentRepository.class);
        wallets = mock(HdWalletRepository.class);
        prices = mock(EthAmountService.class);
        wallet = HdWallet.builder().id(UUID.randomUUID()).network("eip155:11155111").xpub(XPUB).build();
        given(wallets.findForUpdate("eip155:11155111", XPUB)).willReturn(Optional.of(wallet));
        given(prices.quote(any(), any())).willReturn(new EthQuote(WEI, ETH_PRICE));
        CryptoProperties properties = new CryptoProperties("", 11155111L, 3, Duration.ofMinutes(2),
                Duration.ofMinutes(1), "");
        service = new AttemptService(payments, wallets, new XpubAddressDeriver(), prices, properties,
                mock(PlatformTransactionManager.class), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static InitiateAttemptRequest request(UUID attemptId, String amount, String currency, String xpub,
                                                  Instant expiresAt) {
        return new InitiateAttemptRequest(attemptId, "CRYPTO", new BigDecimal(amount), currency, xpub, null,
                expiresAt);
    }

    private static InitiateAttemptRequest request() {
        return request(ATTEMPT, "100.00", "RSD", XPUB, PAYMENT_EXPIRES);
    }

    private CryptoPayment stored(CryptoPaymentStatus status) {
        return CryptoPayment.builder().attemptId(ATTEMPT).wallet(wallet).derivationIndex(0)
                .address(FIRST_ADDRESS.toLowerCase()).asset("ETH").amount(AMOUNT).currency("RSD")
                .ethPrice(ETH_PRICE).expectedWei(WEI).status(status).expiresAt(PAY_UNTIL)
                .settleBy(PAYMENT_EXPIRES).build();
    }

    private CryptoPayment saved() {
        ArgumentCaptor<CryptoPayment> captor = ArgumentCaptor.forClass(CryptoPayment.class);
        verify(payments).saveAndFlush(captor.capture());
        return captor.getValue();
    }

    @Test
    void newAttemptGetsNextAddressAndDeadline() {
        wallet.setNextIndex(1);

        AttemptService.Outcome outcome = service.initiate(request());

        assertThat(outcome.created()).isTrue();
        assertThat(outcome.response()).isEqualTo(new InitiateAttemptResponse(ATTEMPT, "SHOW_ADDRESS",
                "ethereum:" + SECOND_ADDRESS + "@11155111?value=670000000000000", PAY_UNTIL, SECOND_ADDRESS,
                "0.000670", "ETH"));
        assertThat(wallet.getNextIndex()).isEqualTo(2);
    }

    @Test
    void newAttemptIsStoredWithPriceAndBothDeadlines() {
        service.initiate(request());

        CryptoPayment payment = saved();
        assertThat(payment.getAttemptId()).isEqualTo(ATTEMPT);
        assertThat(payment.getWallet()).isSameAs(wallet);
        assertThat(payment.getDerivationIndex()).isZero();
        assertThat(payment.getAddress()).isEqualTo(FIRST_ADDRESS.toLowerCase());
        assertThat(payment.getAmount()).isEqualByComparingTo(AMOUNT);
        assertThat(payment.getCurrency()).isEqualTo("RSD");
        assertThat(payment.getEthPrice()).isEqualTo(ETH_PRICE);
        assertThat(payment.getExpectedWei()).isEqualTo(WEI);
        assertThat(payment.getStatus()).isEqualTo(CryptoPaymentStatus.AWAITING);
        assertThat(payment.getExpiresAt()).isEqualTo(PAY_UNTIL);
        assertThat(payment.getSettleBy()).isEqualTo(PAYMENT_EXPIRES);
    }

    @Test
    void repeatedAttemptKeepsAddressAndAmount() {
        given(payments.findWithWalletByAttemptId(ATTEMPT)).willReturn(Optional.of(stored(CryptoPaymentStatus.AWAITING)));
        given(prices.quote(any(), any())).willReturn(new EthQuote(BigInteger.TEN.pow(18), BigDecimal.ONE));

        AttemptService.Outcome outcome = service.initiate(request(ATTEMPT, "100", "RSD", XPUB, PAYMENT_EXPIRES));

        assertThat(outcome.created()).isFalse();
        assertThat(outcome.response().payTo()).isEqualTo(FIRST_ADDRESS);
        assertThat(outcome.response().payAmount()).isEqualTo("0.000670");
        verifyNoInteractions(prices, wallets);
    }

    @Test
    void twoAttemptsGetDifferentAddresses() {
        String first = service.initiate(request()).response().payTo();
        String second = service.initiate(request(UUID.randomUUID(), "100.00", "RSD", XPUB, PAYMENT_EXPIRES))
                .response().payTo();

        assertThat(first).isEqualTo(FIRST_ADDRESS);
        assertThat(second).isEqualTo(SECOND_ADDRESS);
    }

    @Test
    void differentAmountCurrencyOrXpubIsConflict() {
        given(payments.findWithWalletByAttemptId(ATTEMPT)).willReturn(Optional.of(stored(CryptoPaymentStatus.AWAITING)));

        assertThatThrownBy(() -> service.initiate(request(ATTEMPT, "1.00", "RSD", XPUB, PAYMENT_EXPIRES)))
                .isInstanceOf(AttemptException.Conflict.class);
        assertThatThrownBy(() -> service.initiate(request(ATTEMPT, "100.00", "EUR", XPUB, PAYMENT_EXPIRES)))
                .isInstanceOf(AttemptException.Conflict.class);
        assertThatThrownBy(() -> service.initiate(request(ATTEMPT, "100.00", "RSD", "other", PAYMENT_EXPIRES)))
                .isInstanceOf(AttemptException.Conflict.class);
    }

    @Test
    void tooLittleTimeLeftIsRejected() {
        Instant oneMinuteToPay = NOW.plus(Duration.ofMinutes(3));

        assertThat(service.initiate(request(ATTEMPT, "100.00", "RSD", XPUB, oneMinuteToPay)).created()).isTrue();
        assertThatThrownBy(() -> service.initiate(
                request(UUID.randomUUID(), "100.00", "RSD", XPUB, oneMinuteToPay.minusSeconds(1))))
                .isInstanceOf(AttemptException.Rejected.class)
                .hasMessage("Too little time left to pay");
    }

    @Test
    void invalidXpubIsRejectedBeforeAskingForPrice() {
        assertThatThrownBy(() -> service.initiate(request(ATTEMPT, "100.00", "RSD", "PARKING-001", PAYMENT_EXPIRES)))
                .isInstanceOf(AttemptException.Rejected.class)
                .hasMessage("Merchant wallet is not valid");
        verifyNoInteractions(prices, wallets);
    }

    @Test
    void priceUnavailableSavesNothing() {
        given(prices.quote(any(), any())).willThrow(new PriceUnavailableException("ETH price is too old"));

        assertThatThrownBy(() -> service.initiate(request())).isInstanceOf(PriceUnavailableException.class);
        verifyNoInteractions(wallets);
    }

    @Test
    void parallelRequestReturnsTheAttemptStoredByTheOther() {
        given(payments.findWithWalletByAttemptId(ATTEMPT))
                .willReturn(Optional.empty(), Optional.of(stored(CryptoPaymentStatus.AWAITING)));
        given(payments.saveAndFlush(any())).willThrow(new DataIntegrityViolationException("duplicate key"));

        AttemptService.Outcome outcome = service.initiate(request());

        assertThat(outcome.created()).isFalse();
        assertThat(outcome.response().payTo()).isEqualTo(FIRST_ADDRESS);
    }

    @Test
    void otherDatabaseErrorIsNotHidden() {
        given(payments.saveAndFlush(any())).willThrow(new DataIntegrityViolationException("duplicate address"));

        assertThatThrownBy(() -> service.initiate(request())).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void statusUsesPspNames() {
        assertThat(statusOf(CryptoPaymentStatus.AWAITING).status()).isEqualTo("PENDING");
        assertThat(statusOf(CryptoPaymentStatus.CONFIRMED).status()).isEqualTo("SUCCEEDED");
        assertThat(statusOf(CryptoPaymentStatus.FAILED).status()).isEqualTo("FAILED");
        assertThat(statusOf(CryptoPaymentStatus.EXPIRED).status()).isEqualTo("EXPIRED");
    }

    @Test
    void statusCarriesFiatAmountAndTransactionHash() {
        CryptoPayment payment = stored(CryptoPaymentStatus.CONFIRMED);
        payment.setTxHash("0xabc");
        given(payments.findById(ATTEMPT)).willReturn(Optional.of(payment));

        assertThat(service.find(ATTEMPT)).contains(
                new AttemptStatusResponse(ATTEMPT, "CRYPTO", "SUCCEEDED", AMOUNT, "RSD", "0xabc"));
    }

    private AttemptStatusResponse statusOf(CryptoPaymentStatus status) {
        given(payments.findById(ATTEMPT)).willReturn(Optional.of(stored(status)));
        return service.find(ATTEMPT).orElseThrow();
    }
}
