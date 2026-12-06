package rs.sep.plugin.card.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import rs.sep.plugin.card.bank.BankClient;
import rs.sep.plugin.card.bank.BankPaymentResult;
import rs.sep.plugin.card.model.CardPayment;
import rs.sep.plugin.card.repository.CardPaymentRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Reconciliation: periodicno pita banku za pokusaje koji su predugo otvoreni (INITIATED/PENDING/ERROR).
 * Banka ne ponavlja callback, pa bez ovoga izgubljen callback (plug-in ugasen, mreza) = PSP nikad ne sazna.
 *
 * <p>Krug: (1) u kratkoj transakciji zakljucaj dospele pokusaje i odlozi im sledecu proveru ("uzmi ih"),
 * (2) van transakcije pitaj banku za svaki, (3) ishod upisi istim putem kao callback
 * ({@link PaymentResultService#apply}), pa duplikat callback + reconciler nije problem.
 */
@Slf4j
@Component
public class Reconciler {

    private final CardPaymentRepository payments;
    private final BankClient bankClient;
    private final PaymentResultService resultService;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final Settings settings;

    /**
     * @param minAge      pokusaj bez promene bar ovoliko (callback i poziv banci imaju vremena da stignu)
     * @param recheckAfter posle provere, sledeca najranije za ovoliko
     * @param batchSize   koliko pokusaja u jednom krugu
     * @param noFormAfter ako banka ni posle ovoliko od nastanka pokusaja nema formu (404), pokusaj je FAILED
     * @param alertAfter  pokusaj otvoren duze od ovoga posle isteka forme: log.error, treba da pogleda covek
     */
    public record Settings(Duration minAge, Duration recheckAfter, int batchSize, Duration noFormAfter,
                           Duration alertAfter) {
    }

    // Dva konstruktora: Spring mora da zna koji je njegov (drugi je za testove, sa gotovim Settings).
    @Autowired
    public Reconciler(CardPaymentRepository payments, BankClient bankClient, PaymentResultService resultService,
                      PlatformTransactionManager transactionManager, Clock clock,
                      @Value("${sep.reconciler.min-age:60s}") Duration minAge,
                      @Value("${sep.reconciler.recheck-after:60s}") Duration recheckAfter,
                      @Value("${sep.reconciler.batch-size:20}") int batchSize,
                      @Value("${sep.reconciler.no-form-after:20m}") Duration noFormAfter,
                      @Value("${sep.reconciler.alert-after:30m}") Duration alertAfter) {
        this(payments, bankClient, resultService, transactionManager, clock,
                new Settings(minAge, recheckAfter, batchSize, noFormAfter, alertAfter));
    }

    Reconciler(CardPaymentRepository payments, BankClient bankClient, PaymentResultService resultService,
               PlatformTransactionManager transactionManager, Clock clock, Settings settings) {
        this.payments = payments;
        this.bankClient = bankClient;
        this.resultService = resultService;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
        this.settings = settings;
    }

    @Scheduled(fixedDelayString = "${sep.reconciler.interval:30s}",
            initialDelayString = "${sep.reconciler.initial-delay:30s}")
    public void reconcile() {
        List<UUID> due = claimDue();
        for (UUID attemptId : due) {
            try {
                check(attemptId);
            } catch (RuntimeException e) {
                // Jedan los pokusaj ne sme da zaustavi ostale; proveri se opet posle recheckAfter.
                log.error("Reconciliation of attempt {} failed", attemptId, e);
            }
        }
    }

    /** (1) Kratka transakcija: zakljucaj dospele (SKIP LOCKED) i pomeri im next_check_at u buducnost. */
    List<UUID> claimDue() {
        Instant now = clock.instant();
        List<UUID> due = tx.execute(status -> {
            List<UUID> ids = payments.lockDueForCheck(now.minus(settings.minAge()), now, settings.batchSize());
            if (!ids.isEmpty()) {
                payments.scheduleNextCheck(ids, now.plus(settings.recheckAfter()));
            }
            return ids;
        });
        return due == null ? List.of() : due;
    }

    /** (2) + (3) Za jedan pokusaj: pitaj banku i upisi ishod. */
    void check(UUID attemptId) {
        CardPayment payment = payments.findById(attemptId).orElse(null);
        if (payment == null || payment.getStatus().isFinal()) {
            return; // u medjuvremenu ga je zatvorio callback
        }
        Instant now = clock.instant();

        BankPaymentResult result;
        try {
            result = bankClient.status(payment.getBankMerchantId(), payment.getStan(), payment.getPspTimestamp());
        } catch (HttpClientErrorException.NotFound e) {
            handleNoForm(payment, now);
            return;
        } catch (RestClientException e) {
            log.warn("Reconciler: bank status failed for attempt {} (stan {}): {}", attemptId, payment.getStan(),
                    e.getClass().getSimpleName());
            alertIfStuck(payment, now);
            return;
        }

        PaymentResultService.Result applied = resultService.apply(attemptId, result);
        if (applied == PaymentResultService.Result.APPLIED) {
            log.info("Reconciler closed attempt {} (stan {}) as {}", attemptId, payment.getStan(), result.status());
        } else if (applied == PaymentResultService.Result.NOT_FINAL) {
            alertIfStuck(payment, now);
        }
    }

    /**
     * Banka nema formu za nas STAN. Ako je pokusaj mlad, poziv banci mozda jos traje ili ce ga PSP ponoviti:
     * samo cekamo. Ako je star (duze od trajanja forme), forma vise ne moze nastati, novac nije skinut:
     * zatvaramo kao FAILED, da PSP dobije konacan odgovor.
     */
    private void handleNoForm(CardPayment payment, Instant now) {
        if (payment.getCreatedAt() == null || payment.getCreatedAt().plus(settings.noFormAfter()).isAfter(now)) {
            return;
        }
        BankPaymentResult noForm = new BankPaymentResult(null, payment.getBankMerchantId(), payment.getStan(),
                payment.getPspTimestamp(), "FAILED", null, null);
        if (resultService.apply(payment.getAttemptId(), noForm) == PaymentResultService.Result.APPLIED) {
            log.warn("Reconciler closed attempt {} (stan {}) as FAILED: bank has no form", payment.getAttemptId(),
                    payment.getStan());
        }
    }

    /** Forma je davno istekla, a ishod i dalje nepoznat: to automatika ne resava, javlja se coveku. */
    private void alertIfStuck(CardPayment payment, Instant now) {
        Instant since = payment.getExpiresAt() != null ? payment.getExpiresAt() : payment.getCreatedAt();
        if (since != null && since.plus(settings.alertAfter()).isBefore(now)) {
            log.error("Attempt {} (stan {}) still {} long after expiry; needs manual reconciliation",
                    payment.getAttemptId(), payment.getStan(), payment.getStatus());
        }
    }
}
