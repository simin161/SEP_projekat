package rs.sep.plugin.crypto.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import rs.sep.plugin.crypto.model.CryptoDeposit;
import rs.sep.plugin.crypto.model.CryptoPayment;
import rs.sep.plugin.crypto.model.CryptoPaymentStatus;
import rs.sep.plugin.crypto.model.DepositStatus;
import rs.sep.plugin.crypto.service.DepositRules.Decision;

import java.math.BigInteger;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DepositRulesTest {

    private static final BigInteger EXPECTED = new BigInteger("670000000000000");
    private static final Instant PAY_UNTIL = Instant.parse("2027-01-02T12:13:00Z");
    private static final Instant SETTLE_BY = Instant.parse("2027-01-02T12:15:00Z");

    private static CryptoPayment payment(CryptoPaymentStatus status) {
        return CryptoPayment.builder().expectedWei(EXPECTED).expiresAt(PAY_UNTIL).settleBy(SETTLE_BY)
                .status(status).build();
    }

    private static CryptoDeposit deposit(BigInteger wei, Instant blockTime) {
        return new CryptoDeposit("0xaa", UUID.randomUUID(), "0xbb", wei, 100, blockTime, DepositStatus.SEEN,
                blockTime);
    }

    private static Decision decide(BigInteger wei, Instant blockTime, Instant now) {
        return DepositRules.decide(payment(CryptoPaymentStatus.AWAITING), deposit(wei, blockTime), true, now);
    }

    @Test
    void exactAmountIsAccepted() {
        assertThat(decide(EXPECTED, PAY_UNTIL.minusSeconds(60), PAY_UNTIL)).isEqualTo(Decision.ACCEPT);
    }

    @Test
    void bothDeadlinesAreInclusive() {
        assertThat(decide(EXPECTED, PAY_UNTIL, SETTLE_BY)).isEqualTo(Decision.ACCEPT);
    }

    @Test
    void overpaymentIsAccepted() {
        assertThat(decide(EXPECTED.add(BigInteger.ONE), PAY_UNTIL, PAY_UNTIL)).isEqualTo(Decision.ACCEPT);
    }

    @Test
    void underpayment() {
        assertThat(decide(EXPECTED.subtract(BigInteger.ONE), PAY_UNTIL, PAY_UNTIL)).isEqualTo(Decision.UNDERPAID);
    }

    @Test
    void depositMinedAfterDeadlineIsReturned() {
        assertThat(decide(EXPECTED, PAY_UNTIL.plusSeconds(1), PAY_UNTIL.plusSeconds(40))).isEqualTo(Decision.RETURN);
    }

    @Test
    void minedInTimeButConfirmedAfterSettleByIsReturned() {
        assertThat(decide(EXPECTED, PAY_UNTIL, SETTLE_BY.plusSeconds(1))).isEqualTo(Decision.RETURN);
    }

    @ParameterizedTest
    @EnumSource(value = CryptoPaymentStatus.class, names = "AWAITING", mode = EnumSource.Mode.EXCLUDE)
    void secondDepositIsReturned(CryptoPaymentStatus status) {
        assertThat(DepositRules.decide(payment(status), deposit(EXPECTED, PAY_UNTIL), true, PAY_UNTIL))
                .isEqualTo(Decision.RETURN);
    }

    @ParameterizedTest
    @EnumSource(CryptoPaymentStatus.class)
    void failedTransactionIsIgnored(CryptoPaymentStatus status) {
        assertThat(DepositRules.decide(payment(status), deposit(EXPECTED, PAY_UNTIL), false, PAY_UNTIL))
                .isEqualTo(Decision.IGNORE);
    }
}
