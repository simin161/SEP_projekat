package rs.sep.psp.refund;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import rs.sep.psp.model.Merchant;
import rs.sep.psp.model.Payment;
import rs.sep.psp.repository.PaymentRepository;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** Logika servisa bez baze: repozitorijumi i plug-in su mock-ovi. */
class RefundServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");
    private static final UUID PAYMENT = UUID.fromString("9a7b6c5d-4e3f-4a1b-8c2d-0e1f2a3b4c5d");
    private static final UUID REFUND = UUID.fromString("0b6d1c3e-2f4a-4b5c-8d9e-1a2b3c4d5e6f");
    private static final UUID CARD_ATTEMPT = UUID.fromString("5f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c");
    private static final UUID QR_ATTEMPT = UUID.fromString("6a2d3c0f-9b5e-4d2f-8c8b-3e4f5a6b7c8d");
    private static final String PLUGIN = "http://localhost:8083";
    private static final MerchantRefundRequest REQUEST = new MerchantRefundRequest(PAYMENT.toString(), "ORDER-7");

    private PaymentRepository payments;
    private PaymentRefundRepository refunds;
    private PluginRefundClient plugin;
    private RefundService service;
    private Merchant merchant;

    @BeforeEach
    void setUp() {
        payments = mock(PaymentRepository.class);
        refunds = mock(PaymentRefundRepository.class);
        plugin = mock(PluginRefundClient.class);
        service = new RefundService(payments, refunds, plugin, mock(PlatformTransactionManager.class),
                Clock.fixed(NOW, ZoneOffset.UTC));

        merchant = withId(Merchant.builder().merchantId("parking-local").build(), UUID.randomUUID());
        Payment payment = withId(Payment.builder().merchant(merchant).merchantOrderId("ORDER-7")
                .amount(new BigDecimal("350.00")).currency("RSD").build(), PAYMENT);
        given(payments.findWithMerchant(PAYMENT)).willReturn(Optional.of(payment));
        given(refunds.findSucceededAttempts(PAYMENT)).willReturn(List.of(new RefundTarget(CARD_ATTEMPT, PLUGIN)));
        given(refunds.findByPaymentId(PAYMENT)).willReturn(Optional.of(refund(PaymentRefund.Status.PENDING)),
                Optional.of(refund(PaymentRefund.Status.SUCCEEDED)));
        given(plugin.refund(eq(PLUGIN), any())).willAnswer(inv -> {
            PluginRefundClient.Request sent = inv.getArgument(1);
            return new PluginRefundClient.Response(sent.refundId(), sent.attemptId(), "SUCCEEDED");
        });
    }

    private static <T> T withId(T entity, UUID id) {
        ReflectionTestUtils.setField(entity, "id", id);
        return entity;
    }

    private static PaymentRefund refund(PaymentRefund.Status status) {
        return PaymentRefund.builder().id(REFUND).paymentId(PAYMENT).status(status)
                .refundedAt(status == PaymentRefund.Status.SUCCEEDED ? NOW : null).build();
    }

    @Test
    void chargedPaymentIsRefundedThroughItsPlugin() {
        MerchantRefundResponse response = service.refund(merchant, REQUEST);

        verify(refunds).insertIfAbsent(any(), eq(PAYMENT), eq(NOW));
        verify(plugin).refund(PLUGIN, new PluginRefundClient.Request(REFUND, CARD_ATTEMPT));
        verify(refunds).markSucceeded(REFUND, NOW);
        assertThat(response.status()).isEqualTo("SUCCEEDED");
        assertThat(response.merchantOrderId()).isEqualTo("ORDER-7");
        assertThat(response.amount()).isEqualByComparingTo("350.00");
        assertThat(response.refundedAt()).isEqualTo(NOW);
    }

    @Test
    void paymentChargedTwiceIsRefundedTwice() {
        given(refunds.findSucceededAttempts(PAYMENT)).willReturn(List.of(new RefundTarget(CARD_ATTEMPT, PLUGIN),
                new RefundTarget(QR_ATTEMPT, PLUGIN)));

        service.refund(merchant, REQUEST);

        verify(plugin).refund(PLUGIN, new PluginRefundClient.Request(REFUND, CARD_ATTEMPT));
        verify(plugin).refund(PLUGIN, new PluginRefundClient.Request(REFUND, QR_ATTEMPT));
    }

    @Test
    void alreadyRefundedPaymentDoesNotCallThePluginAgain() {
        given(refunds.findByPaymentId(PAYMENT)).willReturn(Optional.of(refund(PaymentRefund.Status.SUCCEEDED)));

        assertThat(service.refund(merchant, REQUEST).status()).isEqualTo("SUCCEEDED");
        verifyNoInteractions(plugin);
    }

    @Test
    void paymentOfAnotherMerchantIsNotFound() {
        Merchant other = withId(Merchant.builder().merchantId("other").build(), UUID.randomUUID());

        assertThatThrownBy(() -> service.refund(other, REQUEST)).isInstanceOf(RefundException.NotFound.class);
        verifyNoInteractions(plugin);
    }

    @Test
    void wrongOrderIdIsNotFound() {
        MerchantRefundRequest request = new MerchantRefundRequest(PAYMENT.toString(), "ORDER-8");

        assertThatThrownBy(() -> service.refund(merchant, request)).isInstanceOf(RefundException.NotFound.class);
    }

    @Test
    void malformedPaymentIdIsNotFound() {
        MerchantRefundRequest request = new MerchantRefundRequest("not-a-uuid", "ORDER-7");

        assertThatThrownBy(() -> service.refund(merchant, request)).isInstanceOf(RefundException.NotFound.class);
    }

    @Test
    void paymentWithoutSuccessfulAttemptCannotBeRefunded() {
        given(refunds.findSucceededAttempts(PAYMENT)).willReturn(List.of());

        assertThatThrownBy(() -> service.refund(merchant, REQUEST)).isInstanceOf(RefundException.NotRefundable.class);
        verify(refunds, never()).insertIfAbsent(any(), any(), any());
    }

    @Test
    void pluginWithNothingToRefundMarksRefundFailed() {
        given(plugin.refund(any(), any())).willThrow(HttpClientErrorException.create(HttpStatus.CONFLICT, "Conflict",
                null, null, null));

        assertThatThrownBy(() -> service.refund(merchant, REQUEST)).isInstanceOf(RefundException.NotRefundable.class);
        verify(refunds).markFailed(REFUND, NOW);
    }

    @Test
    void unreachablePluginLeavesRefundPending() {
        given(plugin.refund(any(), any())).willThrow(new ResourceAccessException("timeout"));

        assertThatThrownBy(() -> service.refund(merchant, REQUEST)).isInstanceOf(RefundException.Unavailable.class);
        verify(refunds, never()).markSucceeded(any(), any());
        verify(refunds, never()).markFailed(any(), any());
    }
}
