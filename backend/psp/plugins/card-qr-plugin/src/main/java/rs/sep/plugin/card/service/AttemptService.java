package rs.sep.plugin.card.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import rs.sep.plugin.card.bank.BankClient;
import rs.sep.plugin.card.bank.BankCreateFormRequest;
import rs.sep.plugin.card.bank.BankCreateFormResponse;
import rs.sep.plugin.card.dto.AttemptStatusResponse;
import rs.sep.plugin.card.dto.InitiateAttemptRequest;
import rs.sep.plugin.card.dto.InitiateAttemptResponse;
import rs.sep.plugin.card.model.CardPayment;
import rs.sep.plugin.card.model.CardPaymentStatus;
import rs.sep.plugin.card.model.PaymentMethod;
import rs.sep.plugin.card.repository.CardPaymentRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * POST /api/v1/attempts: napravi formu u banci za pokusaj iz PSP-a (ugovor sekcija 1).
 *
 * <p>Tri kratke transakcije, a poziv banci je IZMEDJU njih, van transakcije:
 * <ol>
 *   <li>upisi pokusaj (INITIATED) ili nadji postojeci - idempotentnost po attemptId;</li>
 *   <li>pozovi banku (HTTP, moze da traje sekundama);</li>
 *   <li>upisi ishod: PENDING + podaci forme, FAILED (banka odbila) ili ERROR (banka ne odgovara).</li>
 * </ol>
 * Ponovljen poziv za INITIATED/ERROR ponovo zove banku sa ISTIM stan + pspTimestamp, a banka je po
 * tom kljucu idempotentna, pa nastaje najvise jedna forma.
 */
@Slf4j
@Service
public class AttemptService {

    /** Iz ovih stanja sme (ponovo) da se zove banka. */
    private static final Set<CardPaymentStatus> RETRYABLE = EnumSet.of(CardPaymentStatus.INITIATED,
            CardPaymentStatus.ERROR);

    private final CardPaymentRepository repository;
    private final BankClient bankClient;
    private final TransactionTemplate tx;
    private final Clock clock;

    public AttemptService(CardPaymentRepository repository, BankClient bankClient,
                          PlatformTransactionManager transactionManager, Clock clock) {
        this.repository = repository;
        this.bankClient = bankClient;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /** Rezultat: odgovor za PSP i da li je pokusaj nastao ovim pozivom (201) ili je ponovljen (200). */
    public record Outcome(InitiateAttemptResponse response, boolean created) {
    }

    public Outcome initiate(InitiateAttemptRequest request) {
        // 1. Upis ili postojeci red. pspTimestamp na milisekunde: isti mora da ode i u status upit banci.
        Instant now = clock.instant();
        Instant pspTimestamp = now.truncatedTo(ChronoUnit.MILLIS);
        String returnUrl = request.method() == PaymentMethod.CARD ? request.returnUrl() : null;
        Integer inserted = tx.execute(status -> repository.insertIfAbsent(request.attemptId(),
                request.method().name(), pspTimestamp, request.bankMerchantId(), request.amount(),
                request.currency(), returnUrl, now));
        boolean created = inserted != null && inserted == 1;

        CardPayment payment = load(request.attemptId());
        if (!created && !sameRequest(payment, request)) {
            throw new AttemptException.Conflict();
        }

        switch (payment.getStatus()) {
            case PENDING, SUCCEEDED, EXPIRED -> {
                return new Outcome(toResponse(payment), created);
            }
            case FAILED -> throw new AttemptException.RejectedByBank();
            case INITIATED, ERROR -> {
                // nastavlja se: banka jos nije dala formu
            }
        }

        // 2. Banka (van transakcije: ne drzimo konekciju na bazu i zakljucan red dok cekamo mrezu).
        BankCreateFormResponse form;
        try {
            form = bankClient.createForm(toBankRequest(payment));
        } catch (HttpClientErrorException.BadRequest e) {
            log.warn("Bank rejected form for attempt {} (stan {})", payment.getAttemptId(), payment.getStan());
            tx.executeWithoutResult(status -> repository.transition(payment.getAttemptId(), RETRYABLE,
                    CardPaymentStatus.FAILED, clock.instant()));
            throw new AttemptException.RejectedByBank();
        } catch (RestClientException e) {
            // Timeout, 5xx, 401 (pogresan kljuc)... Ishod nepoznat: forma mozda postoji. Reconciler/ponovni poziv.
            log.warn("Bank call failed for attempt {} (stan {}): {}", payment.getAttemptId(), payment.getStan(),
                    e.getClass().getSimpleName());
            tx.executeWithoutResult(status -> repository.transition(payment.getAttemptId(), RETRYABLE,
                    CardPaymentStatus.ERROR, clock.instant()));
            throw new AttemptException.BankUnavailable(e);
        }

        // 3. Ishod. 0 promenjenih redova = paralelan zahtev je vec upisao istu formu; citamo sta je u bazi.
        tx.executeWithoutResult(status -> repository.markPending(payment.getAttemptId(), form.paymentId(),
                form.paymentUrl(), form.qrText(), form.qrImage(), form.expiresAt(), RETRYABLE, clock.instant()));
        return new Outcome(toResponse(load(payment.getAttemptId())), created);
    }

    public Optional<AttemptStatusResponse> find(UUID attemptId) {
        return repository.findById(attemptId).map(AttemptService::toStatus);
    }

    private CardPayment load(UUID attemptId) {
        return repository.findById(attemptId)
                .orElseThrow(() -> new IllegalStateException("Attempt " + attemptId + " disappeared"));
    }

    /** Ugovor 1.3: isti attemptId mora da nosi iste podatke. Iznos se poredi po vrednosti (350 == 350.00). */
    static boolean sameRequest(CardPayment payment, InitiateAttemptRequest request) {
        return payment.getMethod() == request.method()
                && payment.getAmount().compareTo(request.amount()) == 0
                && payment.getCurrency().equals(request.currency())
                && payment.getBankMerchantId().equals(request.bankMerchantId());
    }

    private static BankCreateFormRequest toBankRequest(CardPayment payment) {
        return new BankCreateFormRequest(payment.getBankMerchantId(), payment.getAmount(), payment.getCurrency(),
                payment.getStan(), payment.getPspTimestamp(), payment.getMethod(), payment.getReturnUrl());
    }

    static InitiateAttemptResponse toResponse(CardPayment payment) {
        if (payment.getMethod() == PaymentMethod.IPS_QR) {
            return new InitiateAttemptResponse(payment.getAttemptId(), InitiateAttemptResponse.Action.SHOW_QR,
                    null, payment.getQrPayload(), payment.getQrImage(), payment.getExpiresAt());
        }
        return new InitiateAttemptResponse(payment.getAttemptId(), InitiateAttemptResponse.Action.REDIRECT,
                payment.getPaymentUrl(), null, null, payment.getExpiresAt());
    }

    /** INITIATED i ERROR su interna stanja: za PSP ishod jos nije poznat, dakle PENDING. */
    static AttemptStatusResponse toStatus(CardPayment payment) {
        String status = RETRYABLE.contains(payment.getStatus())
                ? CardPaymentStatus.PENDING.name()
                : payment.getStatus().name();
        return new AttemptStatusResponse(payment.getAttemptId(), payment.getMethod(), status, payment.getAmount(),
                payment.getCurrency(), payment.getStan(), payment.getPspTimestamp(),
                payment.getGlobalTransactionId(), payment.getAcquirerTimestamp());
    }
}
