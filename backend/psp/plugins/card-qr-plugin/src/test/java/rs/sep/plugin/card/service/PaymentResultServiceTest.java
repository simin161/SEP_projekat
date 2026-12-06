package rs.sep.plugin.card.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import rs.sep.plugin.card.bank.BankPaymentResult;
import rs.sep.plugin.card.model.CardPayment;
import rs.sep.plugin.card.model.CardPaymentStatus;
import rs.sep.plugin.card.model.OutboxEvent;
import rs.sep.plugin.card.model.PaymentMethod;
import rs.sep.plugin.card.repository.CallbackInboxRepository;
import rs.sep.plugin.card.repository.CardPaymentRepository;
import rs.sep.plugin.card.repository.OutboxEventRepository;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class PaymentResultServiceTest {

    private static final UUID ATTEMPT = UUID.fromString("5f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c");
    private static final Instant NOW = Instant.parse("2026-12-05T12:05:00Z");
    private static final Instant PSP_TS = Instant.parse("2026-12-05T12:00:00.123Z");
    private static final Instant ACQ_TS = Instant.parse("2026-12-05T12:03:41.512345Z");
    private static final String GTID = "07222af3-24f7-4e74-b51a-44de9670463d";

    private CardPaymentRepository payments;
    private CallbackInboxRepository inbox;
    private OutboxEventRepository outbox;
    private PaymentResultService service;

    @BeforeEach
    void setUp() {
        payments = mock(CardPaymentRepository.class);
        inbox = mock(CallbackInboxRepository.class);
        outbox = mock(OutboxEventRepository.class);
        service = new PaymentResultService(payments, inbox, outbox, JsonMapper.builder().build(),
                Clock.fixed(NOW, ZoneOffset.UTC), "psp.attempt-results");
    }

    private static BankPaymentResult bank(String status) {
        boolean ok = "SUCCEEDED".equals(status);
        return new BankPaymentResult("100007", "PARKING-001", 17, PSP_TS, status, ok ? GTID : null,
                ok ? ACQ_TS : null);
    }

    private static CardPayment payment(CardPaymentStatus status) {
        return CardPayment.builder().attemptId(ATTEMPT).method(PaymentMethod.IPS_QR).stan(17).pspTimestamp(PSP_TS)
                .bankMerchantId("PARKING-001").amount(new BigDecimal("350.00")).currency("RSD").status(status)
                .build();
    }

    @Test
    void successIsWrittenWithOutboxMessageInSameCall() {
        given(inbox.insertIfAbsent(ATTEMPT, "SUCCEEDED", GTID, ACQ_TS, NOW)).willReturn(1);
        given(payments.finish(eq(ATTEMPT), anyCollection(), eq(CardPaymentStatus.SUCCEEDED), eq(GTID), eq(ACQ_TS),
                eq(NOW))).willReturn(1);
        given(payments.findById(ATTEMPT)).willReturn(Optional.of(payment(CardPaymentStatus.SUCCEEDED)));

        assertThat(service.apply(ATTEMPT, bank("SUCCEEDED"))).isEqualTo(PaymentResultService.Result.APPLIED);

        ArgumentCaptor<UUID> eventId = ArgumentCaptor.forClass(UUID.class);
        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        verify(outbox).insert(eventId.capture(), eq(ATTEMPT), eq(OutboxEvent.ATTEMPT_RESULT),
                eq("psp.attempt-results"), payload.capture(), eq(NOW));
        assertThat(payload.getValue())
                .contains("\"eventId\":\"" + eventId.getValue() + "\"")
                .contains("\"attemptId\":\"" + ATTEMPT + "\"")
                .contains("\"status\":\"SUCCEEDED\"")
                .contains("\"amount\":350.00")
                .contains("\"stan\":17")
                .contains("\"pspTimestamp\":\"2026-12-05T12:00:00.123Z\"")
                .contains("\"globalTransactionId\":\"" + GTID + "\"")
                .contains("\"acquirerTimestamp\":\"2026-12-05T12:03:41.512345Z\"");
    }

    @Test
    void repeatedResultStopsAtInbox() {
        given(inbox.insertIfAbsent(any(), any(), any(), any(), any())).willReturn(0);

        assertThat(service.apply(ATTEMPT, bank("SUCCEEDED"))).isEqualTo(PaymentResultService.Result.DUPLICATE);
        verifyNoInteractions(payments, outbox);
    }

    @Test
    void pendingFromBankChangesNothing() {
        assertThat(service.apply(ATTEMPT, bank("PENDING"))).isEqualTo(PaymentResultService.Result.NOT_FINAL);
        verifyNoInteractions(inbox, payments, outbox);
    }

    @Test
    void differentFinalResultIsConflictWithoutOutbox() {
        given(inbox.insertIfAbsent(any(), any(), any(), any(), any())).willReturn(1);
        given(payments.finish(any(), anyCollection(), any(), any(), any(), any())).willReturn(0);
        given(payments.findById(ATTEMPT)).willReturn(Optional.of(payment(CardPaymentStatus.EXPIRED)));

        assertThat(service.apply(ATTEMPT, bank("SUCCEEDED"))).isEqualTo(PaymentResultService.Result.CONFLICT);
        verifyNoInteractions(outbox);
    }

    @Test
    void failedAndExpiredAreFinal() {
        given(inbox.insertIfAbsent(any(), any(), any(), any(), any())).willReturn(1);
        given(payments.finish(any(), anyCollection(), any(), any(), any(), any())).willReturn(1);
        given(payments.findById(ATTEMPT)).willReturn(Optional.of(payment(CardPaymentStatus.FAILED)));

        assertThat(service.apply(ATTEMPT, bank("FAILED"))).isEqualTo(PaymentResultService.Result.APPLIED);
        verify(payments).finish(eq(ATTEMPT), anyCollection(), eq(CardPaymentStatus.FAILED), eq(null), eq(null),
                eq(NOW));
        assertThat(PaymentResultService.finalStatus("EXPIRED")).isEqualTo(CardPaymentStatus.EXPIRED);
        assertThat(PaymentResultService.finalStatus("SOMETHING")).isNull();
    }

    @Test
    void openStatesAreTheOnlySourceOfTransition() {
        assertThat(PaymentResultService.OPEN).containsExactlyInAnyOrder(CardPaymentStatus.INITIATED,
                CardPaymentStatus.PENDING, CardPaymentStatus.ERROR);
    }
}
