package rs.sep.bank.form;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.bank.repository.PaymentFormRepository;

import java.time.Clock;

@Slf4j
@Component
@RequiredArgsConstructor
public class PaymentFormExpiryJob {

    private final PaymentFormRepository paymentFormRepository;
    private final Clock clock;

    //60000 milisekundi, ili 60 sekundi
    @Scheduled(fixedDelay = 60000)
    @Transactional
    public void expireForms() {
        int expired = paymentFormRepository.expireOld(clock.instant());
        if (expired > 0) {
            log.info("Expired {} payment forms", expired);
        }
    }
}