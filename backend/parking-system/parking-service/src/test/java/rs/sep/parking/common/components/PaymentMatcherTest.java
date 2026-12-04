package rs.sep.parking.common.components;

import org.junit.jupiter.api.Test;
import rs.sep.parking.common.constants.StatusReasons;
import rs.sep.parking.dto.psp.PspEvent;
import rs.sep.parking.model.ParkingOrder;
import rs.sep.parking.model.enums.PspEventType;

import java.math.BigDecimal;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class PaymentMatcherTest {

    private final PaymentMatcher match = new PaymentMatcher();

    @Test
    void matchingPaymentHasNoReason() {
        assertThat(match.mismatchReason(order("100.00", "RSD", "p-1"), event("100.0", "RSD", "p-1"))).isEmpty();
    }

    @Test
    void differentAmount() {
        assertThat(match.mismatchReason(order("100.00", "RSD", "p-1"), event("99.99", "RSD", "p-1")))
                .contains(StatusReasons.AMOUNT_MISMATCH);
    }

    @Test
    void missingAmountIsAMismatch() {
        assertThat(match.mismatchReason(order("100.00", "RSD", "p-1"), event(null, "RSD", "p-1")))
                .contains(StatusReasons.AMOUNT_MISMATCH);
    }

    @Test
    void differentCurrency() {
        assertThat(match.mismatchReason(order("100.00", "RSD", "p-1"), event("100.00", "EUR", "p-1")))
                .contains(StatusReasons.CURRENCY_MISMATCH);
    }

    @Test
    void differentPaymentId() {
        assertThat(match.mismatchReason(order("100.00", "RSD", "p-1"), event("100.00", "RSD", "p-2")))
                .contains(StatusReasons.PAYMENT_ID_MISMATCH);
    }

    @Test
    void missingStoredPaymentIdIsAccepted() {
        assertThat(match.mismatchReason(order("100.00", "RSD", null), event("100.00", "RSD", "p-2"))).isEmpty();
    }

    private static ParkingOrder order(String amount, String currency, String pspPaymentId) {
        return ParkingOrder.builder()
                .amount(new BigDecimal(amount))
                .currency(currency)
                .pspPaymentId(pspPaymentId)
                .build();
    }

    private static PspEvent event(String amount, String currency, String paymentId) {
        return new PspEvent("evt-1", PspEventType.PAYMENT_SUCCEEDED, paymentId, "o-1",
                amount == null ? null : new BigDecimal(amount), currency, "gtx-1",
                Instant.parse("2026-11-24T19:35:00Z"));
    }
}
