package rs.sep.plugin.crypto.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import rs.sep.plugin.crypto.chain.ChainUnavailableException;
import rs.sep.plugin.crypto.dto.RefundRequest;
import rs.sep.plugin.crypto.dto.RefundResponse;
import rs.sep.plugin.crypto.model.CryptoPayment;
import rs.sep.plugin.crypto.model.CryptoPaymentStatus;
import rs.sep.plugin.crypto.model.CryptoRefund;
import rs.sep.plugin.crypto.model.RefundStatus;
import rs.sep.plugin.crypto.repository.CryptoPaymentRepository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class RefundServiceTest {

    private static final UUID ATTEMPT = UUID.fromString("5f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c");
    private static final UUID REFUND = UUID.fromString("7f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c");
    private static final Instant CONFIRMED_AT = Instant.parse("2027-01-02T12:30:00Z");
    private static final RefundRequest REQUEST = new RefundRequest(REFUND, ATTEMPT);

    private CryptoPaymentRepository payments;
    private RefundSender sender;
    private RefundService service;

    @BeforeEach
    void setUp() {
        payments = mock(CryptoPaymentRepository.class);
        sender = mock(RefundSender.class);
        service = new RefundService(payments, sender);
    }

    private void payment(CryptoPaymentStatus status) {
        given(payments.findById(ATTEMPT)).willReturn(Optional.of(CryptoPayment.builder().attemptId(ATTEMPT)
                .amount(new BigDecimal("200.00")).currency("RSD").status(status).txHash("0xaa").build()));
    }

    private void refund(RefundStatus status, Instant confirmedAt) {
        given(sender.send("0xaa", REFUND)).willReturn(CryptoRefund.builder().depositTxHash("0xaa").refundId(REFUND)
                .refundTxHash("0xbb").status(status).confirmedAt(confirmedAt).build());
    }

    @Test
    void sentRefundIsPending() {
        payment(CryptoPaymentStatus.CONFIRMED);
        refund(RefundStatus.SENT, null);

        assertThat(service.refund(REQUEST)).isEqualTo(new RefundResponse(REFUND, ATTEMPT, "PENDING",
                new BigDecimal("200.00"), "RSD", "0xbb", null));
    }

    @Test
    void confirmedRefundIsSucceeded() {
        payment(CryptoPaymentStatus.CONFIRMED);
        refund(RefundStatus.CONFIRMED, CONFIRMED_AT);

        assertThat(service.refund(REQUEST)).isEqualTo(new RefundResponse(REFUND, ATTEMPT, "SUCCEEDED",
                new BigDecimal("200.00"), "RSD", "0xbb", CONFIRMED_AT));
    }

    @Test
    void failedRefundTransactionIsNotRefundable() {
        payment(CryptoPaymentStatus.CONFIRMED);
        refund(RefundStatus.FAILED, CONFIRMED_AT);

        assertThatThrownBy(() -> service.refund(REQUEST))
                .isInstanceOf(RefundException.NotRefundable.class)
                .hasMessage("Refund transaction failed");
    }

    @Test
    void unknownAttemptIsNotFound() {
        given(payments.findById(ATTEMPT)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.refund(REQUEST)).isInstanceOf(RefundException.NotFound.class);
        verifyNoInteractions(sender);
    }

    @ParameterizedTest
    @EnumSource(value = CryptoPaymentStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "CONFIRMED")
    void attemptThatWasNotChargedIsNotRefundable(CryptoPaymentStatus status) {
        payment(status);

        assertThatThrownBy(() -> service.refund(REQUEST))
                .isInstanceOf(RefundException.NotRefundable.class)
                .hasMessage("Attempt was not charged");
        verifyNoInteractions(sender);
    }

    @Test
    void unavailableNodeIsReported() {
        payment(CryptoPaymentStatus.CONFIRMED);
        given(sender.send("0xaa", REFUND)).willThrow(new ChainUnavailableException("timeout"));

        assertThatThrownBy(() -> service.refund(REQUEST))
                .isInstanceOf(RefundException.Unavailable.class)
                .hasMessage("Crypto network is not available");
    }
}
