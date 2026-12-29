package rs.sep.psp.service;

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
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class PaymentResultWebhookTest {

    private static final UUID PAYMENT_ID = UUID.randomUUID();
    private static final UUID ATTEMPT_ID = UUID.randomUUID();
    private static final AttemptResultDTO SUCCESS = new AttemptResultDTO("event-1", ATTEMPT_ID.toString(),
            "SUCCEEDED", new BigDecimal("200"), "RSD", "GTX-1", null);

    @Mock
    PaymentRepository paymentRepository;
    @Mock
    PaymentAttemptRepository paymentAttemptRepository;
    @Mock
    WebhookOutbox webhookOutbox;

    @InjectMocks
    PaymentService service;

    private static Payment payment() {
        Payment payment = Payment.builder().amount(new BigDecimal("200.00")).currency("RSD").build();
        ReflectionTestUtils.setField(payment, "id", PAYMENT_ID);
        return payment;
    }

    @Test
    void successQueuesWebhook() {
        Payment paid = payment();
        given(paymentAttemptRepository.finish(ATTEMPT_ID, AttemptStatus.SUCCEEDED)).willReturn(1);
        given(paymentAttemptRepository.findById(ATTEMPT_ID))
                .willReturn(Optional.of(PaymentAttempt.builder().payment(payment()).build()));
        given(paymentRepository.markSucceeded(PAYMENT_ID, "GTX-1")).willReturn(1);
        given(paymentRepository.findWithMerchant(PAYMENT_ID)).willReturn(Optional.of(paid));

        assertThat(service.applyResult(SUCCESS)).contains(paid);

        verify(webhookOutbox).enqueue(paid, "payment.succeeded");
    }

    @Test
    void duplicateResultQueuesNothing() {
        given(paymentAttemptRepository.finish(ATTEMPT_ID, AttemptStatus.SUCCEEDED)).willReturn(0);

        assertThat(service.applyResult(SUCCESS)).isEmpty();

        verifyNoInteractions(webhookOutbox);
    }

    @Test
    void expiryQueuesWebhook() {
        Payment expired = payment();
        given(paymentRepository.markExpired(PAYMENT_ID)).willReturn(1);
        given(paymentRepository.findWithMerchant(PAYMENT_ID)).willReturn(Optional.of(expired));

        assertThat(service.expire(PAYMENT_ID)).isTrue();

        verify(webhookOutbox).enqueue(expired, "payment.expired");
    }

    @Test
    void alreadyClosedPaymentDoesNotExpire() {
        given(paymentRepository.markExpired(PAYMENT_ID)).willReturn(0);

        assertThat(service.expire(PAYMENT_ID)).isFalse();

        verifyNoInteractions(webhookOutbox);
    }
}
