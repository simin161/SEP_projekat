package rs.sep.plugin.card.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;
import rs.sep.plugin.card.bank.BankClient;
import rs.sep.plugin.card.bank.BankPaymentResult;
import rs.sep.plugin.card.model.CardPayment;
import rs.sep.plugin.card.model.CardPaymentStatus;
import rs.sep.plugin.card.model.PaymentMethod;
import rs.sep.plugin.card.repository.CardPaymentRepository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class CallbackServiceTest {

    private static final UUID ATTEMPT = UUID.fromString("5f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c");
    private static final Instant PSP_TS = Instant.parse("2026-12-05T12:00:00.123Z");

    private CardPaymentRepository payments;
    private BankClient bank;
    private PaymentResultService resultService;
    private CallbackService service;

    @BeforeEach
    void setUp() {
        payments = mock(CardPaymentRepository.class);
        bank = mock(BankClient.class);
        resultService = mock(PaymentResultService.class);
        service = new CallbackService(payments, bank, resultService);
    }

    private static BankPaymentResult result(String status) {
        return new BankPaymentResult("100007", "PARKING-001", 17, PSP_TS, status,
                "SUCCEEDED".equals(status) ? "gtid-1" : null, null);
    }

    private static CardPayment payment(CardPaymentStatus status) {
        return CardPayment.builder().attemptId(ATTEMPT).method(PaymentMethod.IPS_QR).stan(17).pspTimestamp(PSP_TS)
                .bankMerchantId("PARKING-001").amount(BigDecimal.TEN).currency("RSD").status(status).build();
    }

    @Test
    void outcomeComesFromSignedStatusNotFromCallbackBody() {
        given(payments.findByBankMerchantIdAndStanAndPspTimestamp("PARKING-001", 17, PSP_TS))
                .willReturn(Optional.of(payment(CardPaymentStatus.PENDING)));
        BankPaymentResult fromStatus = result("FAILED");
        given(bank.status("PARKING-001", 17, PSP_TS)).willReturn(fromStatus);
        given(resultService.apply(ATTEMPT, fromStatus)).willReturn(PaymentResultService.Result.APPLIED);

        // Lazni callback tvrdi SUCCEEDED, banka kaze FAILED -> upisuje se FAILED.
        assertThat(service.handle(result("SUCCEEDED"))).contains(PaymentResultService.Result.APPLIED);
        verify(resultService).apply(ATTEMPT, fromStatus);
    }

    @Test
    void unknownPaymentIsEmpty() {
        given(payments.findByBankMerchantIdAndStanAndPspTimestamp(any(), any(Long.class), any()))
                .willReturn(Optional.empty());

        assertThat(service.handle(result("SUCCEEDED"))).isEmpty();
        verifyNoInteractions(bank, resultService);
    }

    @Test
    void alreadyClosedAttemptDoesNotCallBank() {
        given(payments.findByBankMerchantIdAndStanAndPspTimestamp("PARKING-001", 17, PSP_TS))
                .willReturn(Optional.of(payment(CardPaymentStatus.SUCCEEDED)));

        assertThat(service.handle(result("SUCCEEDED"))).contains(PaymentResultService.Result.DUPLICATE);
        verifyNoInteractions(bank, resultService);
    }

    @Test
    void bankDownLeavesAttemptOpen() {
        given(payments.findByBankMerchantIdAndStanAndPspTimestamp("PARKING-001", 17, PSP_TS))
                .willReturn(Optional.of(payment(CardPaymentStatus.PENDING)));
        given(bank.status(any(), any(Long.class), any())).willThrow(new ResourceAccessException("timeout"));

        assertThatThrownBy(() -> service.handle(result("SUCCEEDED")))
                .isInstanceOf(CallbackService.BankUnavailable.class);
        verifyNoInteractions(resultService);
    }
}
