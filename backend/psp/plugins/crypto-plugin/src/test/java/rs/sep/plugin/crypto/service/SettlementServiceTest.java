package rs.sep.plugin.crypto.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.json.JsonAssert;
import org.springframework.test.json.JsonCompareMode;
import rs.sep.plugin.crypto.model.CryptoDeposit;
import rs.sep.plugin.crypto.model.CryptoPayment;
import rs.sep.plugin.crypto.model.CryptoPaymentStatus;
import rs.sep.plugin.crypto.model.DepositStatus;
import rs.sep.plugin.crypto.repository.CryptoDepositRepository;
import rs.sep.plugin.crypto.repository.CryptoPaymentRepository;
import rs.sep.plugin.crypto.repository.OutboxEventRepository;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class SettlementServiceTest {

    private static final UUID ATTEMPT = UUID.fromString("5f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c");
    private static final Instant NOW = Instant.parse("2027-01-02T12:10:00Z");
    private static final BigInteger EXPECTED = new BigInteger("670000000000000");
    private static final String TOPIC = "psp.attempt-results";

    private CryptoPaymentRepository payments;
    private CryptoDepositRepository deposits;
    private OutboxEventRepository outbox;
    private CryptoPayment payment;
    private SettlementService service;

    @BeforeEach
    void setUp() {
        payments = mock(CryptoPaymentRepository.class);
        deposits = mock(CryptoDepositRepository.class);
        outbox = mock(OutboxEventRepository.class);
        payment = CryptoPayment.builder().attemptId(ATTEMPT).amount(new BigDecimal("100.00")).currency("RSD")
                .expectedWei(EXPECTED).expiresAt(NOW.plusSeconds(180)).settleBy(NOW.plusSeconds(300)).build();
        given(payments.findForUpdate(ATTEMPT)).willReturn(Optional.of(payment));
        service = new SettlementService(payments, deposits, outbox, JsonMapper.builder().build(),
                Clock.fixed(NOW, ZoneOffset.UTC), TOPIC);
    }

    private CryptoDeposit deposit(String txHash, BigInteger wei) {
        CryptoDeposit deposit = new CryptoDeposit(txHash, ATTEMPT, "0xbb", wei, 100, NOW.minusSeconds(40),
                DepositStatus.SEEN, NOW.minusSeconds(38));
        given(deposits.findAttemptId(txHash)).willReturn(Optional.of(ATTEMPT));
        given(deposits.findById(txHash)).willReturn(Optional.of(deposit));
        return deposit;
    }

    private void verifyOneEvent(String status, String txHash) {
        ArgumentCaptor<UUID> eventId = ArgumentCaptor.forClass(UUID.class);
        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        verify(outbox, times(1)).insert(eventId.capture(), eq(ATTEMPT), eq("AttemptResult"), eq(TOPIC),
                payload.capture(), eq(NOW));
        JsonAssert.comparator(JsonCompareMode.STRICT).assertIsMatch("""
                {"eventId":"%s","attemptId":"%s","method":"CRYPTO","status":"%s","amount":100.00,"currency":"RSD",
                 "globalTransactionId":%s,"occurredAt":"2027-01-02T12:10:00Z"}
                """.formatted(eventId.getValue(), ATTEMPT, status, txHash), payload.getValue());
    }

    @Test
    void acceptedDepositQueuesOneSucceededEventWithTxHash() {
        CryptoDeposit deposit = deposit("0xaa", EXPECTED);

        service.settle("0xaa", true);

        assertThat(payment.getStatus()).isEqualTo(CryptoPaymentStatus.CONFIRMED);
        assertThat(payment.getTxHash()).isEqualTo("0xaa");
        assertThat(deposit.getStatus()).isEqualTo(DepositStatus.ACCEPTED);
        verifyOneEvent("SUCCEEDED", "\"0xaa\"");
    }

    @Test
    void underpaymentFailsAttemptAndIsReturned() {
        CryptoDeposit deposit = deposit("0xaa", EXPECTED.subtract(BigInteger.ONE));

        service.settle("0xaa", true);

        assertThat(payment.getStatus()).isEqualTo(CryptoPaymentStatus.FAILED);
        assertThat(payment.getTxHash()).isNull();
        assertThat(deposit.getStatus()).isEqualTo(DepositStatus.TO_RETURN);
        verifyOneEvent("FAILED", "null");
    }

    @Test
    void settlingTwiceQueuesOneEvent() {
        CryptoDeposit deposit = deposit("0xaa", EXPECTED);

        service.settle("0xaa", true);
        service.settle("0xaa", true);

        assertThat(deposit.getStatus()).isEqualTo(DepositStatus.ACCEPTED);
        verifyOneEvent("SUCCEEDED", "\"0xaa\"");
    }

    @Test
    void secondDepositIsReturnedAndKeepsFirstTxHash() {
        deposit("0xaa", EXPECTED);
        CryptoDeposit second = deposit("0xcc", EXPECTED);

        service.settle("0xaa", true);
        service.settle("0xcc", true);

        assertThat(second.getStatus()).isEqualTo(DepositStatus.TO_RETURN);
        assertThat(payment.getTxHash()).isEqualTo("0xaa");
        verifyOneEvent("SUCCEEDED", "\"0xaa\"");
    }

    @Test
    void failedTransactionLeavesAttemptOpen() {
        CryptoDeposit deposit = deposit("0xaa", EXPECTED);

        service.settle("0xaa", false);

        assertThat(deposit.getStatus()).isEqualTo(DepositStatus.IGNORED);
        assertThat(payment.getStatus()).isEqualTo(CryptoPaymentStatus.AWAITING);
        verifyNoInteractions(outbox);
    }

    @Test
    void expiredAttemptQueuesExpiredEvent() {
        service.expire(ATTEMPT);

        assertThat(payment.getStatus()).isEqualTo(CryptoPaymentStatus.EXPIRED);
        verifyOneEvent("EXPIRED", "null");
    }

    @Test
    void expireDoesNotTouchFinishedAttempt() {
        payment.setStatus(CryptoPaymentStatus.CONFIRMED);

        service.expire(ATTEMPT);

        assertThat(payment.getStatus()).isEqualTo(CryptoPaymentStatus.CONFIRMED);
        verifyNoInteractions(outbox);
    }

    @Test
    void expireChecksAgainForUnconfirmedDeposit() {
        given(deposits.existsByAttemptIdAndStatus(ATTEMPT, DepositStatus.SEEN)).willReturn(true);

        service.expire(ATTEMPT);

        assertThat(payment.getStatus()).isEqualTo(CryptoPaymentStatus.AWAITING);
        verify(outbox, times(0)).insert(any(), any(), any(), any(), any(), any());
    }

    @Test
    void dropMarksOnlyUnconfirmedDeposit() {
        CryptoDeposit deposit = deposit("0xaa", EXPECTED);

        service.drop("0xaa");
        assertThat(deposit.getStatus()).isEqualTo(DepositStatus.DROPPED);

        deposit.setStatus(DepositStatus.ACCEPTED);
        service.drop("0xaa");
        assertThat(deposit.getStatus()).isEqualTo(DepositStatus.ACCEPTED);
    }
}
