package rs.sep.parking.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import rs.sep.parking.client.PspClient;
import rs.sep.parking.common.constants.StatusReasons;
import rs.sep.parking.dto.psp.RefundRequest;
import rs.sep.parking.dto.psp.RefundResponse;
import rs.sep.parking.exceptions.PspRefundRejectedException;
import rs.sep.parking.exceptions.PspUnavailableException;
import rs.sep.parking.model.ParkingOrder;
import rs.sep.parking.model.enums.OrderStatus;
import rs.sep.parking.model.enums.OrderType;
import rs.sep.parking.model.enums.StatusEntityType;
import rs.sep.parking.repositories.ParkingOrderRepository;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** Logika posla bez baze: repozitorijum i PSP su mock-ovi, sat je fiksiran. */
class RefundJobTest {

    private static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");
    private static final UUID ORDER_ID = UUID.fromString("3c2b1a09-8f7e-4d6c-9b5a-4f3e2d1c0b9a");

    private ParkingOrderRepository orders;
    private PspClient psp;
    private StatusHistoryService history;
    private RefundJob job;
    private ParkingOrder order;

    @BeforeEach
    void setUp() {
        orders = mock(ParkingOrderRepository.class);
        psp = mock(PspClient.class);
        history = mock(StatusHistoryService.class);
        job = new RefundJob(orders, psp, history, mock(PlatformTransactionManager.class),
                Clock.fixed(NOW, ZoneOffset.UTC));

        order = ParkingOrder.builder().type(OrderType.INITIAL).status(OrderStatus.REFUND_REQUIRED)
                .durationMin(60).amount(new BigDecimal("100.00")).currency("RSD")
                .merchantOrderId("o-1").pspPaymentId("p-1").globalTransactionId("GTX-1").build();
        given(orders.lockDueRefunds(NOW, RefundJob.BATCH_SIZE)).willReturn(List.of(ORDER_ID));
        given(orders.findById(ORDER_ID)).willReturn(Optional.of(order));
        given(orders.findLockedByMerchantOrderId("o-1")).willReturn(Optional.of(order));
    }

    private static RefundResponse succeeded() {
        return new RefundResponse("r-1", "p-1", "o-1", "SUCCEEDED", new BigDecimal("100.00"), "RSD", NOW);
    }

    @Test
    void successfulRefundMarksOrderRefunded() {
        given(psp.refund(new RefundRequest("p-1", "o-1"))).willReturn(succeeded());

        job.run();

        verify(orders).leaseRefunds(List.of(ORDER_ID), NOW.plus(RefundJob.LEASE));
        assertThat(order.getStatus()).isEqualTo(OrderStatus.REFUNDED);
        verify(history).recordPaymentStatusChange(StatusEntityType.ORDER, order.getId(), OrderStatus.REFUND_REQUIRED,
                OrderStatus.REFUNDED, StatusReasons.REFUND_COMPLETED);
    }

    @Test
    void unavailablePspIsRetriedLaterWithBackoff() {
        order.setRefundAttempts(2);
        given(psp.refund(any())).willThrow(new PspUnavailableException("down"));

        job.run();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.REFUND_REQUIRED);
        assertThat(order.getRefundAttempts()).isEqualTo(3);
        assertThat(order.getRefundNextAttemptAt()).isEqualTo(NOW.plus(Duration.ofMinutes(4)));
        verifyNoInteractions(history);
    }

    @Test
    void rejectedRefundWaitsLongerAndStaysRequired() {
        given(psp.refund(any())).willThrow(new PspRefundRejectedException("409"));

        job.run();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.REFUND_REQUIRED);
        assertThat(order.getRefundNextAttemptAt()).isEqualTo(NOW.plus(RefundJob.REJECTED_RETRY));
    }

    @Test
    void orderWithoutPaymentIdIsNotSentToPsp() {
        order.setPspPaymentId(null);

        job.run();

        verifyNoInteractions(psp);
        assertThat(order.getRefundNextAttemptAt()).isEqualTo(NOW.plus(RefundJob.REJECTED_RETRY));
    }

    @Test
    void orderNoLongerWaitingForRefundIsSkipped() {
        order.setStatus(OrderStatus.REFUNDED);

        job.run();

        verifyNoInteractions(psp, history);
    }

    @Test
    void nothingDueMeansNoLeaseAndNoCalls() {
        given(orders.lockDueRefunds(any(), anyInt())).willReturn(List.of());

        job.run();

        verify(orders, never()).leaseRefunds(any(), any());
        verifyNoInteractions(psp);
    }

    @Test
    void backoffDoublesUpToOneHour() {
        assertThat(RefundJob.backoff(1)).isEqualTo(Duration.ofMinutes(1));
        assertThat(RefundJob.backoff(2)).isEqualTo(Duration.ofMinutes(2));
        assertThat(RefundJob.backoff(4)).isEqualTo(Duration.ofMinutes(8));
        assertThat(RefundJob.backoff(7)).isEqualTo(Duration.ofHours(1));
        assertThat(RefundJob.backoff(50)).isEqualTo(Duration.ofHours(1));
    }
}
