package rs.sep.plugin.card.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import rs.sep.plugin.card.bank.BankClient;
import rs.sep.plugin.card.bank.BankPaymentResult;
import rs.sep.plugin.card.model.CardPayment;
import rs.sep.plugin.card.model.CardPaymentStatus;
import rs.sep.plugin.card.model.PaymentMethod;
import rs.sep.plugin.card.repository.CardPaymentRepository;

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
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class ReconcilerTest {

    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");
    private static final Instant PSP_TS = Instant.parse("2026-12-06T09:50:00.123Z");
    private static final UUID ATTEMPT = UUID.fromString("5f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c");

    private CardPaymentRepository payments;
    private BankClient bank;
    private PaymentResultService resultService;
    private Reconciler reconciler;

    @BeforeEach
    void setUp() {
        payments = mock(CardPaymentRepository.class);
        bank = mock(BankClient.class);
        resultService = mock(PaymentResultService.class);
        reconciler = new Reconciler(payments, bank, resultService, mock(PlatformTransactionManager.class),
                Clock.fixed(NOW, ZoneOffset.UTC), new Reconciler.Settings(Duration.ofSeconds(60),
                Duration.ofSeconds(60), 20, Duration.ofMinutes(20), Duration.ofMinutes(30)));
    }

    private static CardPayment payment(CardPaymentStatus status, Instant createdAt) {
        return CardPayment.builder().attemptId(ATTEMPT).method(PaymentMethod.IPS_QR).stan(17).pspTimestamp(PSP_TS)
                .bankMerchantId("PARKING-001").amount(BigDecimal.TEN).currency("RSD").status(status)
                .createdAt(createdAt).expiresAt(createdAt.plus(Duration.ofMinutes(15))).build();
    }

    private static BankPaymentResult bank(String status) {
        return new BankPaymentResult("100007", "PARKING-001", 17, PSP_TS, status,
                "SUCCEEDED".equals(status) ? "gtid" : null, null);
    }

    private static HttpClientErrorException notFound() {
        return HttpClientErrorException.create(HttpStatus.NOT_FOUND, "Not Found", HttpHeaders.EMPTY, new byte[0], null);
    }

    @Test
    void claimLocksDueAttemptsAndPostponesNextCheck() {
        given(payments.lockDueForCheck(NOW.minusSeconds(60), NOW, 20)).willReturn(List.of(ATTEMPT));

        assertThat(reconciler.claimDue()).containsExactly(ATTEMPT);
        verify(payments).scheduleNextCheck(List.of(ATTEMPT), NOW.plusSeconds(60));
    }

    @Test
    void nothingDueMeansNoUpdate() {
        given(payments.lockDueForCheck(any(), any(), anyInt())).willReturn(List.of());

        reconciler.reconcile();

        verify(payments, never()).scheduleNextCheck(any(), any());
        verifyNoInteractions(bank);
    }

    @Test
    void lostCallbackIsRecoveredFromBankStatus() {
        given(payments.lockDueForCheck(any(), any(), anyInt())).willReturn(List.of(ATTEMPT));
        given(payments.findById(ATTEMPT)).willReturn(Optional.of(payment(CardPaymentStatus.PENDING,
                NOW.minusSeconds(600))));
        BankPaymentResult succeeded = bank("SUCCEEDED");
        given(bank.status("PARKING-001", 17, PSP_TS)).willReturn(succeeded);
        given(resultService.apply(ATTEMPT, succeeded)).willReturn(PaymentResultService.Result.APPLIED);

        reconciler.reconcile();

        verify(resultService).apply(ATTEMPT, succeeded);
    }

    @Test
    void expiredFormIsClosedAsExpired() {
        given(payments.findById(ATTEMPT)).willReturn(Optional.of(payment(CardPaymentStatus.PENDING,
                NOW.minusSeconds(1200))));
        BankPaymentResult expired = bank("EXPIRED");
        given(bank.status(any(), anyLong(), any())).willReturn(expired);

        reconciler.check(ATTEMPT);

        verify(resultService).apply(ATTEMPT, expired);
    }

    @Test
    void closedInTheMeantimeIsSkipped() {
        given(payments.findById(ATTEMPT)).willReturn(Optional.of(payment(CardPaymentStatus.SUCCEEDED,
                NOW.minusSeconds(600))));

        reconciler.check(ATTEMPT);

        verifyNoInteractions(bank, resultService);
    }

    @Test
    void bankDownLeavesAttemptOpen() {
        given(payments.findById(ATTEMPT)).willReturn(Optional.of(payment(CardPaymentStatus.PENDING,
                NOW.minusSeconds(600))));
        given(bank.status(any(), anyLong(), any())).willThrow(new ResourceAccessException("timeout"));

        reconciler.check(ATTEMPT);

        verifyNoInteractions(resultService);
    }

    @Test
    void youngAttemptWithoutBankFormKeepsWaiting() {
        given(payments.findById(ATTEMPT)).willReturn(Optional.of(payment(CardPaymentStatus.ERROR,
                NOW.minusSeconds(120))));
        given(bank.status(any(), anyLong(), any())).willThrow(notFound());

        reconciler.check(ATTEMPT);

        verifyNoInteractions(resultService);
    }

    @Test
    void oldAttemptWithoutBankFormIsFailed() {
        given(payments.findById(ATTEMPT)).willReturn(Optional.of(payment(CardPaymentStatus.ERROR,
                NOW.minus(Duration.ofMinutes(21)))));
        given(bank.status(any(), anyLong(), any())).willThrow(notFound());
        given(resultService.apply(eq(ATTEMPT), any())).willReturn(PaymentResultService.Result.APPLIED);

        reconciler.check(ATTEMPT);

        ArgumentCaptor<BankPaymentResult> applied = ArgumentCaptor.forClass(BankPaymentResult.class);
        verify(resultService).apply(eq(ATTEMPT), applied.capture());
        assertThat(applied.getValue().status()).isEqualTo("FAILED");
        assertThat(applied.getValue().globalTransactionId()).isNull();
    }

    @Test
    void oneBrokenAttemptDoesNotStopTheRound() {
        UUID other = UUID.randomUUID();
        given(payments.lockDueForCheck(any(), any(), anyInt())).willReturn(List.of(ATTEMPT, other));
        given(payments.findById(ATTEMPT)).willThrow(new IllegalStateException("boom"));
        given(payments.findById(other)).willReturn(Optional.empty());

        reconciler.reconcile();

        verify(payments).findById(other);
    }
}
