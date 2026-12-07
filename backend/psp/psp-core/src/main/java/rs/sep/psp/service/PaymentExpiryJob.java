package rs.sep.psp.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import rs.sep.psp.client.WebhookClient;
import rs.sep.psp.model.Payment;
import rs.sep.psp.repository.PaymentRepository;

import java.time.Clock;

@Slf4j
@Component
@RequiredArgsConstructor
public class PaymentExpiryJob {

    private final PaymentRepository paymentRepository;
    private final PaymentService paymentService;
    private final WebhookClient webhookClient;
    private final Clock clock;

    @Scheduled(fixedDelay = 60000)
    public void expirePayments() {
        for (Payment payment : paymentRepository.findExpired(clock.instant())) {
            if (paymentService.expire(payment.getId())) {
                log.info("Payment {} EXPIRED", payment.getId());
                webhookClient.send(payment, "payment.expired");
            }
        }
    }
}