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
import rs.sep.plugin.card.bank.BankCreateFormRequest;
import rs.sep.plugin.card.bank.BankCreateFormResponse;
import rs.sep.plugin.card.dto.InitiateAttemptRequest;
import rs.sep.plugin.card.dto.InitiateAttemptResponse;
import rs.sep.plugin.card.model.CardPayment;
import rs.sep.plugin.card.model.CardPaymentStatus;
import rs.sep.plugin.card.model.PaymentMethod;
import rs.sep.plugin.card.repository.CardPaymentRepository;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Logika servisa bez baze: repozitorijum i banka su mock-ovi. SQL upiti (ON CONFLICT, uslovni UPDATE)
 * se proveravaju rucno nad Postgres-om (korak3_objasnenje.md).
 */
class AttemptServiceTest {

    private static final UUID ATTEMPT = UUID.fromString("5f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c");
    private static final Instant NOW = Instant.parse("2026-12-05T12:00:00.123456789Z");
    private static final Instant PSP_TS = Instant.parse("2026-12-05T12:00:00.123Z");
    private static final Instant EXPIRES = Instant.parse("2026-12-05T12:15:00Z");

    private CardPaymentRepository repository;
    private BankClient bank;
    private AttemptService service;

    @BeforeEach
    void setUp() {
        repository = mock(CardPaymentRepository.class);
        bank = mock(BankClient.class);
        // TransactionTemplate nad mock menadzerom: samo izvrsi callback (begin/commit su no-op).
        service = new AttemptService(repository, bank, mock(PlatformTransactionManager.class),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static InitiateAttemptRequest qrRequest() {
        return new InitiateAttemptRequest(ATTEMPT, PaymentMethod.IPS_QR, new BigDecimal("350.00"), "RSD",
                "PARKING-001", null);
    }

    private static CardPayment stored(PaymentMethod method, CardPaymentStatus status) {
        return CardPayment.builder().attemptId(ATTEMPT).method(method).stan(17).pspTimestamp(PSP_TS)
                .bankMerchantId("PARKING-001").amount(new BigDecimal("350.00")).currency("RSD")
                .returnUrl(method == PaymentMethod.CARD ? "http://psp/return" : null)
                .status(status).build();
    }

    private static CardPayment pendingQr() {
        CardPayment payment = stored(PaymentMethod.IPS_QR, CardPaymentStatus.PENDING);
        payment.setBankPaymentId("100007");
        payment.setQrPayload("K:PR|V:01");
        payment.setQrImage("iVBOR");
        payment.setExpiresAt(EXPIRES);
        return payment;
    }

    @Test
    void newAttemptCreatesBankFormAndReturnsQr() {
        given(repository.insertIfAbsent(eq(ATTEMPT), eq("IPS_QR"), eq(PSP_TS), eq("PARKING-001"),
                any(), eq("RSD"), eq(null), eq(NOW))).willReturn(1);
        given(repository.findById(ATTEMPT)).willReturn(
                Optional.of(stored(PaymentMethod.IPS_QR, CardPaymentStatus.INITIATED)), Optional.of(pendingQr()));
        given(bank.createForm(any())).willReturn(new BankCreateFormResponse("100007", PaymentMethod.IPS_QR,
                EXPIRES, "K:PR|V:01", "iVBOR", null));

        AttemptService.Outcome outcome = service.initiate(qrRequest());

        assertThat(outcome.created()).isTrue();
        assertThat(outcome.response().action()).isEqualTo(InitiateAttemptResponse.Action.SHOW_QR);
        assertThat(outcome.response().qrText()).isEqualTo("K:PR|V:01");
        assertThat(outcome.response().qrImage()).isEqualTo("iVBOR");
        assertThat(outcome.response().expiresAt()).isEqualTo(EXPIRES);

        ArgumentCaptor<BankCreateFormRequest> sent = ArgumentCaptor.forClass(BankCreateFormRequest.class);
        verify(bank).createForm(sent.capture());
        assertThat(sent.getValue().stan()).isEqualTo(17);
        assertThat(sent.getValue().pspTimestamp()).isEqualTo(PSP_TS);
        verify(repository).markPending(eq(ATTEMPT), eq("100007"), eq(null), eq("K:PR|V:01"), eq("iVBOR"),
                eq(EXPIRES), anyCollection(), eq(NOW));
    }

    @Test
    void pspTimestampIsTruncatedToMillis() {
        given(repository.insertIfAbsent(any(), any(), any(), any(), any(), any(), any(), any())).willReturn(1);
        given(repository.findById(ATTEMPT)).willReturn(Optional.of(pendingQr()));

        service.initiate(qrRequest());

        verify(repository).insertIfAbsent(eq(ATTEMPT), eq("IPS_QR"), eq(PSP_TS), any(), any(), any(), any(),
                eq(NOW));
    }

    @Test
    void repeatedRequestForPendingAttemptDoesNotCallBankAgain() {
        given(repository.insertIfAbsent(any(), any(), any(), any(), any(), any(), any(), any())).willReturn(0);
        given(repository.findById(ATTEMPT)).willReturn(Optional.of(pendingQr()));

        AttemptService.Outcome outcome = service.initiate(qrRequest());

        assertThat(outcome.created()).isFalse();
        assertThat(outcome.response().qrText()).isEqualTo("K:PR|V:01");
        verifyNoInteractions(bank);
    }

    @Test
    void sameAmountWithOtherScaleIsTheSameRequest() {
        given(repository.insertIfAbsent(any(), any(), any(), any(), any(), any(), any(), any())).willReturn(0);
        given(repository.findById(ATTEMPT)).willReturn(Optional.of(pendingQr()));
        InitiateAttemptRequest request = new InitiateAttemptRequest(ATTEMPT, PaymentMethod.IPS_QR,
                new BigDecimal("350"), "RSD", "PARKING-001", null);

        assertThat(service.initiate(request).created()).isFalse();
    }

    @Test
    void sameAttemptIdWithOtherAmountIsConflict() {
        given(repository.insertIfAbsent(any(), any(), any(), any(), any(), any(), any(), any())).willReturn(0);
        given(repository.findById(ATTEMPT)).willReturn(Optional.of(pendingQr()));
        InitiateAttemptRequest request = new InitiateAttemptRequest(ATTEMPT, PaymentMethod.IPS_QR,
                new BigDecimal("1.00"), "RSD", "PARKING-001", null);

        assertThatThrownBy(() -> service.initiate(request)).isInstanceOf(AttemptException.Conflict.class);
        verifyNoInteractions(bank);
    }

    @Test
    void attemptInErrorIsRetriedWithSameStanAndTimestamp() {
        given(repository.insertIfAbsent(any(), any(), any(), any(), any(), any(), any(), any())).willReturn(0);
        given(repository.findById(ATTEMPT)).willReturn(
                Optional.of(stored(PaymentMethod.IPS_QR, CardPaymentStatus.ERROR)), Optional.of(pendingQr()));
        given(bank.createForm(any())).willReturn(new BankCreateFormResponse("100007", PaymentMethod.IPS_QR,
                EXPIRES, "K:PR|V:01", "iVBOR", null));

        AttemptService.Outcome outcome = service.initiate(qrRequest());

        assertThat(outcome.created()).isFalse();
        ArgumentCaptor<BankCreateFormRequest> sent = ArgumentCaptor.forClass(BankCreateFormRequest.class);
        verify(bank).createForm(sent.capture());
        assertThat(sent.getValue().stan()).isEqualTo(17);
        assertThat(sent.getValue().pspTimestamp()).isEqualTo(PSP_TS);
    }

    @Test
    void cardSendsReturnUrlAndRedirects() {
        CardPayment initiated = stored(PaymentMethod.CARD, CardPaymentStatus.INITIATED);
        CardPayment pending = stored(PaymentMethod.CARD, CardPaymentStatus.PENDING);
        pending.setPaymentUrl("http://localhost:8086/pay/card/100008?t=x");
        pending.setExpiresAt(EXPIRES);
        given(repository.insertIfAbsent(any(), any(), any(), any(), any(), any(), any(), any())).willReturn(1);
        given(repository.findById(ATTEMPT)).willReturn(Optional.of(initiated), Optional.of(pending));
        given(bank.createForm(any())).willReturn(new BankCreateFormResponse("100008", PaymentMethod.CARD,
                EXPIRES, null, null, "http://localhost:8086/pay/card/100008?t=x"));

        AttemptService.Outcome outcome = service.initiate(new InitiateAttemptRequest(ATTEMPT, PaymentMethod.CARD,
                new BigDecimal("350.00"), "RSD", "PARKING-001", "http://psp/return"));

        assertThat(outcome.response().action()).isEqualTo(InitiateAttemptResponse.Action.REDIRECT);
        assertThat(outcome.response().redirectUrl()).isEqualTo("http://localhost:8086/pay/card/100008?t=x");
        ArgumentCaptor<BankCreateFormRequest> sent = ArgumentCaptor.forClass(BankCreateFormRequest.class);
        verify(bank).createForm(sent.capture());
        assertThat(sent.getValue().returnUrl()).isEqualTo("http://psp/return");
    }

    @Test
    void bankBadRequestMarksFailed() {
        given(repository.insertIfAbsent(any(), any(), any(), any(), any(), any(), any(), any())).willReturn(1);
        given(repository.findById(ATTEMPT)).willReturn(
                Optional.of(stored(PaymentMethod.IPS_QR, CardPaymentStatus.INITIATED)));
        given(bank.createForm(any())).willThrow(HttpClientErrorException.create(HttpStatus.BAD_REQUEST,
                "Bad Request", HttpHeaders.EMPTY, new byte[0], null));

        assertThatThrownBy(() -> service.initiate(qrRequest())).isInstanceOf(AttemptException.RejectedByBank.class);
        verify(repository).transition(eq(ATTEMPT), anyCollection(), eq(CardPaymentStatus.FAILED), eq(NOW));
        verify(repository, never()).markPending(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void bankTimeoutMarksError() {
        given(repository.insertIfAbsent(any(), any(), any(), any(), any(), any(), any(), any())).willReturn(1);
        given(repository.findById(ATTEMPT)).willReturn(
                Optional.of(stored(PaymentMethod.IPS_QR, CardPaymentStatus.INITIATED)));
        given(bank.createForm(any())).willThrow(new ResourceAccessException("Read timed out"));

        assertThatThrownBy(() -> service.initiate(qrRequest())).isInstanceOf(AttemptException.BankUnavailable.class);
        verify(repository).transition(eq(ATTEMPT), anyCollection(), eq(CardPaymentStatus.ERROR), eq(NOW));
    }

    @Test
    void failedAttemptStaysRejectedWithoutCallingBank() {
        given(repository.insertIfAbsent(any(), any(), any(), any(), any(), any(), any(), any())).willReturn(0);
        given(repository.findById(ATTEMPT)).willReturn(
                Optional.of(stored(PaymentMethod.IPS_QR, CardPaymentStatus.FAILED)));

        assertThatThrownBy(() -> service.initiate(qrRequest())).isInstanceOf(AttemptException.RejectedByBank.class);
        verifyNoInteractions(bank);
    }

    @Test
    void internalStatesAreReportedAsPending() {
        assertThat(AttemptService.toStatus(stored(PaymentMethod.CARD, CardPaymentStatus.INITIATED)).status())
                .isEqualTo("PENDING");
        assertThat(AttemptService.toStatus(stored(PaymentMethod.CARD, CardPaymentStatus.ERROR)).status())
                .isEqualTo("PENDING");
        assertThat(AttemptService.toStatus(stored(PaymentMethod.CARD, CardPaymentStatus.SUCCEEDED)).status())
                .isEqualTo("SUCCEEDED");
    }
}
