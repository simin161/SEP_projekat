package rs.sep.plugin.card.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import rs.sep.plugin.card.bank.BankClient;
import rs.sep.plugin.card.bank.BankRefundResult;
import rs.sep.plugin.card.dto.RefundRequest;
import rs.sep.plugin.card.dto.RefundResponse;
import rs.sep.plugin.card.model.CardPayment;
import rs.sep.plugin.card.model.CardPaymentStatus;
import rs.sep.plugin.card.model.CardRefund;
import rs.sep.plugin.card.model.PaymentMethod;
import rs.sep.plugin.card.repository.CardPaymentRepository;
import rs.sep.plugin.card.repository.CardRefundRepository;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** Logika servisa bez baze: repozitorijumi i banka su mock-ovi. */
class RefundServiceTest {

    private static final UUID ATTEMPT = UUID.fromString("5f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c");
    private static final UUID REFUND = UUID.fromString("0b6d1c3e-2f4a-4b5c-8d9e-1a2b3c4d5e6f");
    private static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");
    private static final Instant PSP_TS = Instant.parse("2026-12-14T09:50:00.123Z");
    private static final RefundRequest REQUEST = new RefundRequest(REFUND, ATTEMPT);

    private CardPaymentRepository payments;
    private CardRefundRepository refunds;
    private BankClient bank;
    private RefundService service;

    @BeforeEach
    void setUp() {
        payments = mock(CardPaymentRepository.class);
        refunds = mock(CardRefundRepository.class);
        bank = mock(BankClient.class);
        service = new RefundService(payments, refunds, bank, mock(PlatformTransactionManager.class),
                Clock.fixed(NOW, ZoneOffset.UTC));
        given(payments.findById(ATTEMPT)).willReturn(Optional.of(payment(CardPaymentStatus.SUCCEEDED)));
    }

    private static CardPayment payment(CardPaymentStatus status) {
        return CardPayment.builder().attemptId(ATTEMPT).method(PaymentMethod.CARD).stan(17).pspTimestamp(PSP_TS)
                .bankMerchantId("PARKING-001").amount(new BigDecimal("350.00")).currency("RSD")
                .status(status).build();
    }

    private static CardRefund refund(CardRefund.Status status) {
        boolean done = status == CardRefund.Status.SUCCEEDED;
        return CardRefund.builder().attemptId(ATTEMPT).refundId(REFUND).status(status)
                .amount(done ? new BigDecimal("350.00") : null).currency(done ? "RSD" : null)
                .globalTransactionId(done ? "gtid-refund" : null).refundedAt(done ? NOW : null).build();
    }

    @Test
    void successfulAttemptIsRefundedByTheBank() {
        given(refunds.findById(ATTEMPT)).willReturn(Optional.of(refund(CardRefund.Status.PENDING)),
                Optional.of(refund(CardRefund.Status.SUCCEEDED)));
        given(bank.refund("PARKING-001", 17, PSP_TS)).willReturn(new BankRefundResult("100052", "SUCCEEDED",
                new BigDecimal("350.00"), "RSD", "gtid-refund", "gtid-payment", NOW));

        RefundResponse response = service.refund(REQUEST);

        verify(refunds).insertIfAbsent(ATTEMPT, REFUND, NOW);
        verify(refunds).markSucceeded(ATTEMPT, new BigDecimal("350.00"), "RSD", "gtid-refund", NOW, NOW);
        assertThat(response.status()).isEqualTo("SUCCEEDED");
        assertThat(response.globalTransactionId()).isEqualTo("gtid-refund");
        assertThat(response.amount()).isEqualByComparingTo("350.00");
    }

    @Test
    void alreadyRefundedAttemptDoesNotCallTheBankAgain() {
        given(refunds.findById(ATTEMPT)).willReturn(Optional.of(refund(CardRefund.Status.SUCCEEDED)));

        RefundResponse response = service.refund(REQUEST);

        assertThat(response.status()).isEqualTo("SUCCEEDED");
        verifyNoInteractions(bank);
    }

    @Test
    void attemptThatWasNotChargedCannotBeRefunded() {
        given(payments.findById(ATTEMPT)).willReturn(Optional.of(payment(CardPaymentStatus.FAILED)));

        assertThatThrownBy(() -> service.refund(REQUEST)).isInstanceOf(RefundException.NotRefundable.class);
        verifyNoInteractions(bank, refunds);
    }

    @Test
    void unknownAttemptIsNotFound() {
        given(payments.findById(ATTEMPT)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.refund(REQUEST)).isInstanceOf(RefundException.NotFound.class);
    }

    @Test
    void bankWithNothingToRefundMarksRefundFailed() {
        given(refunds.findById(ATTEMPT)).willReturn(Optional.of(refund(CardRefund.Status.PENDING)));
        given(bank.refund(any(), anyLong(), any())).willThrow(HttpClientErrorException.create(HttpStatus.CONFLICT,
                "Conflict", null, null, null));

        assertThatThrownBy(() -> service.refund(REQUEST)).isInstanceOf(RefundException.NotRefundable.class);
        verify(refunds).markFailed(ATTEMPT, NOW);
    }

    @Test
    void unreachableBankLeavesRefundPendingForRetry() {
        given(refunds.findById(ATTEMPT)).willReturn(Optional.of(refund(CardRefund.Status.PENDING)));
        given(bank.refund(any(), anyLong(), any())).willThrow(new ResourceAccessException("timeout"));

        assertThatThrownBy(() -> service.refund(REQUEST)).isInstanceOf(RefundException.BankUnavailable.class);
        verify(refunds, never()).markFailed(any(), any());
        verify(refunds, never()).markSucceeded(any(), any(), any(), any(), any(), any());
    }
}
