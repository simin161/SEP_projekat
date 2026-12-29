package rs.sep.psp.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import rs.sep.psp.dto.request.AttemptResultDTO;
import rs.sep.psp.model.Payment;
import rs.sep.psp.model.PaymentAttempt;
import rs.sep.psp.model.enums.AttemptStatus;
import rs.sep.psp.repository.PaymentAttemptRepository;
import rs.sep.psp.repository.PaymentRepository;
import rs.sep.psp.webhook.WebhookOutbox;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class PaymentAmountTest {

    private static final UUID PAYMENT_ID = UUID.randomUUID();
    private static final UUID ATTEMPT_ID = UUID.randomUUID();

    @Mock
    PaymentRepository paymentRepository;

    @Mock
    PaymentAttemptRepository paymentAttemptRepository;

    @Mock
    WebhookOutbox webhookOutbox;

    @InjectMocks
    PaymentService service;

    private Payment payment;

    // pre svakog testa: u mockovanoj bazi je placanje od 200 RSD
    @BeforeEach
    void setUp() {
        payment = Payment.builder().amount(new BigDecimal("200.00")).currency("RSD").build();
        ReflectionTestUtils.setField(payment, "id", PAYMENT_ID);
        PaymentAttempt attempt = PaymentAttempt.builder().payment(payment).method("IPS_QR").build();

        given(paymentAttemptRepository.finish(ATTEMPT_ID, AttemptStatus.SUCCEEDED)).willReturn(1); //vraca 1 za finish
        given(paymentAttemptRepository.findById(ATTEMPT_ID)).willReturn(Optional.of(attempt)); //vraca gornji attempt
    }

    // pravi poruku kakvu salje plugin
    private AttemptResultDTO result(String amount, String currency) {
        return new AttemptResultDTO("event-1", ATTEMPT_ID.toString(), "SUCCEEDED",
                new BigDecimal(amount), currency, "GTX-1", null);
    }

    @Test
    void sameAmountMakesPaymentSuccessful() {
        given(paymentRepository.markSucceeded(PAYMENT_ID, "GTX-1")).willReturn(1);
        given(paymentRepository.findWithMerchant(PAYMENT_ID)).willReturn(Optional.of(payment));

        assertThat(service.applyResult(result("200", "RSD"))).contains(payment);
    }

    @Test
    void differentAmountDoesNotMakePaymentSuccessful() {
        assertThat(service.applyResult(result("20", "RSD"))).isEmpty();

        verify(paymentRepository, never()).markSucceeded(any(), any());
    }

    @Test
    void differentCurrencyDoesNotMakePaymentSuccessful() {
        assertThat(service.applyResult(result("200", "EUR"))).isEmpty();

        verify(paymentRepository, never()).markSucceeded(any(), any());
    }

    @Test
    void secondSuccessfulAttemptIsMarkedForRefund() {
        given(paymentRepository.markSucceeded(PAYMENT_ID, "GTX-1")).willReturn(0);

        assertThat(service.applyResult(result("200", "RSD"))).isEmpty();

        verify(paymentAttemptRepository)
                .changeStatus(ATTEMPT_ID, AttemptStatus.SUCCEEDED, AttemptStatus.REFUND_REQUIRED);
    }
}