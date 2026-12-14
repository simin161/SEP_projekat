package rs.sep.bank.refund;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import rs.sep.bank.model.BankAccount;
import rs.sep.bank.model.BankMerchant;
import rs.sep.bank.model.BankTransaction;
import rs.sep.bank.model.PaymentForm;
import rs.sep.bank.model.enums.TransactionStatus;
import rs.sep.bank.model.enums.TransactionType;
import rs.sep.bank.repository.BankMerchantRepository;
import rs.sep.bank.repository.BankTransactionRepository;
import rs.sep.bank.repository.PaymentFormRepository;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class RefundServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");
    private static final Instant PSP_TIMESTAMP = Instant.parse("2026-12-14T09:50:00Z");
    private static final RefundRequest REQUEST = new RefundRequest("PARKING-001", 41L, PSP_TIMESTAMP);

    private BankMerchantRepository merchants;
    private PaymentFormRepository forms;
    private RefundRepository refunds;
    private BankTransactionRepository transactions;
    private RefundService service;

    private final BankMerchant merchant = BankMerchant.builder().merchantId("PARKING-001").build();
    private final PaymentForm form = PaymentForm.builder().paymentId("100052").merchant(merchant).build();
    private final BankAccount account = BankAccount.builder().currency("RSD").build();
    private final BankTransaction reservation = BankTransaction.builder().paymentForm(form)
            .type(TransactionType.RESERVATION).status(TransactionStatus.SUCCEEDED).account(account)
            .amount(new BigDecimal("100.00")).currency("RSD").globalTransactionId("gtid-payment").build();

    @BeforeEach
    void setUp() {
        merchants = mock(BankMerchantRepository.class);
        forms = mock(PaymentFormRepository.class);
        refunds = mock(RefundRepository.class);
        transactions = mock(BankTransactionRepository.class);
        service = new RefundService(merchants, forms, refunds, transactions, Clock.fixed(NOW, ZoneOffset.UTC));

        given(merchants.findById("PARKING-001")).willReturn(Optional.of(merchant));
        given(forms.findByMerchantAndStanAndPspTimestamp(merchant, 41L, PSP_TIMESTAMP)).willReturn(Optional.of(form));
        given(refunds.findSucceededReservationForUpdate(form)).willReturn(Optional.of(reservation));
        given(refunds.findSucceededRefund(reservation)).willReturn(Optional.empty());
        given(refunds.release(any(), any())).willReturn(1);
        given(transactions.save(any())).willAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void chargedPaymentIsReturnedToTheAccount() {
        RefundResponse response = service.refund(REQUEST);

        verify(refunds).release(account.getId(), new BigDecimal("100.00"));
        ArgumentCaptor<BankTransaction> saved = ArgumentCaptor.forClass(BankTransaction.class);
        verify(transactions).save(saved.capture());
        BankTransaction refund = saved.getValue();
        assertThat(refund.getType()).isEqualTo(TransactionType.REFUND);
        assertThat(refund.getStatus()).isEqualTo(TransactionStatus.SUCCEEDED);
        assertThat(refund.getParentTransaction()).isSameAs(reservation);
        assertThat(refund.getAmount()).isEqualByComparingTo("100.00");
        assertThat(refund.getGlobalTransactionId()).isNotBlank().isNotEqualTo("gtid-payment");

        assertThat(response.status()).isEqualTo("SUCCEEDED");
        assertThat(response.paymentId()).isEqualTo("100052");
        assertThat(response.paymentTransactionId()).isEqualTo("gtid-payment");
        assertThat(response.refundedAt()).isEqualTo(NOW);
    }

    @Test
    void secondRequestReturnsTheFirstRefundWithoutMovingMoneyAgain() {
        BankTransaction earlier = BankTransaction.builder().type(TransactionType.REFUND)
                .status(TransactionStatus.SUCCEEDED).amount(new BigDecimal("100.00")).currency("RSD")
                .globalTransactionId("gtid-refund").acquirerTimestamp(NOW.minusSeconds(60)).build();
        given(refunds.findSucceededRefund(reservation)).willReturn(Optional.of(earlier));

        RefundResponse response = service.refund(REQUEST);

        assertThat(response.globalTransactionId()).isEqualTo("gtid-refund");
        verify(refunds, never()).release(any(), any());
        verify(transactions, never()).save(any());
    }

    @Test
    void paymentWithoutChargeCannotBeRefunded() {
        given(refunds.findSucceededReservationForUpdate(form)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.refund(REQUEST)).isInstanceOf(RefundException.NotRefundable.class);
        verify(refunds, never()).release(any(), any());
    }

    @Test
    void unknownPaymentIsNotFound() {
        given(forms.findByMerchantAndStanAndPspTimestamp(merchant, 41L, PSP_TIMESTAMP)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.refund(REQUEST)).isInstanceOf(RefundException.NotFound.class);
    }

    @Test
    void unknownMerchantIsNotFound() {
        given(merchants.findById("PARKING-001")).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.refund(REQUEST)).isInstanceOf(RefundException.NotFound.class);
    }

    @Test
    void missingReservedMoneyStopsTheRefund() {
        given(refunds.release(any(), any())).willReturn(0);

        assertThatThrownBy(() -> service.refund(REQUEST)).isInstanceOf(IllegalStateException.class);
        verify(transactions, never()).save(any());
    }
}
