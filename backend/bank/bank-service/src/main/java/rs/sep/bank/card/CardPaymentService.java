package rs.sep.bank.card;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.bank.dto.PaymentResultDTO;
import rs.sep.bank.exception.PaymentException;
import rs.sep.bank.model.BankAccount;
import rs.sep.bank.model.Card;
import rs.sep.bank.model.PaymentForm;
import rs.sep.bank.model.enums.CardStatus;
import rs.sep.bank.model.enums.PaymentMethod;
import rs.sep.bank.repository.PaymentFormRepository;
import rs.sep.bank.service.PaymentProcessingService;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.YearMonth;
import java.util.Locale;
import java.util.Optional;

/**
 * Korak 4 za karticu: provera kartice i placanje.
 *
 * <p>Jedan pokusaj po formi (spec. 4.d): kad forma prodje proveru, svaki neuspeh posle toga je trosi
 * ({@link PaymentProcessingService#fail}) i banka salje callback FAILED. Inace bi se na istoj formi
 * CVV mogao pogadjati (1000 mogucnosti).
 *
 * <p>Kupac za pogresne podatke kartice uvek vidi istu poruku; tacan razlog ide samo u
 * bank_transaction.failure_reason (bez PAN-a), da stranica ne otkriva koji podatak je bio tacan.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CardPaymentService {

    static final String INVALID_CARD = "Card details are invalid";
    static final String EXPIRED_CARD = "Card has expired";

    private final PaymentFormRepository paymentFormRepository;
    private final PaymentProcessingService paymentProcessingService;
    private final CardRepository cardRepository;
    private final CardCrypto cardCrypto;
    private final Clock clock;

    @Transactional
    public PaymentResultDTO pay(String paymentId, CardPaymentRequest request) {
        // 1-2: forma postoji, kartična je, NEW i nije istekla. Ovo ne trosi formu (nema sta da se trosi).
        PaymentForm form = paymentFormRepository.findById(paymentId)
                .orElseThrow(() -> new PaymentException("Payment not found"));
        paymentProcessingService.checkForm(form, PaymentMethod.CARD);

        // 3: provere samo nad unetim podacima, bez baze.
        String pan = request.digitsOnlyPan();
        if (pan == null || pan.length() < 12 || pan.length() > 19 || !luhnValid(pan)) {
            return reject(form, null, "Card number fails the Luhn check", INVALID_CARD);
        }
        Optional<YearMonth> expiry = parseExpiry(request.getExpiry());
        if (expiry.isEmpty()) {
            return reject(form, null, "Expiry month out of range", INVALID_CARD);
        }
        if (expiry.get().isBefore(YearMonth.now(clock))) {
            // Kartica vazi do kraja meseca isteka (12/29 vazi i 31. 12. 2029).
            return reject(form, null, "Card expired (entered date)", EXPIRED_CARD);
        }

        // 4: kartica po HMAC-u PAN-a, pa njena pravila.
        Card card = cardRepository.findByPanHash(cardCrypto.panHash(pan)).orElse(null);
        if (card == null) {
            return reject(form, null, "Card not found", INVALID_CARD);
        }
        if (card.getStatus() != CardStatus.ACTIVE) {
            return reject(form, card, "Card is not active", INVALID_CARD);
        }
        if (!normalizeName(card.getHolderName()).equals(normalizeName(request.getHolderName()))) {
            return reject(form, card, "Holder name does not match", INVALID_CARD);
        }
        if (card.getExpiryMonth() != expiry.get().getMonthValue() || card.getExpiryYear() != expiry.get().getYear()) {
            return reject(form, card, "Expiry date does not match", INVALID_CARD);
        }

        // 5: CVV se racuna iz kartice i poredi u konstantnom vremenu.
        String expectedCvv = cardCrypto.cvv(pan, card.getExpiryMonth(), card.getExpiryYear(), card.getServiceCode());
        if (!MessageDigest.isEqual(expectedCvv.getBytes(StandardCharsets.US_ASCII),
                String.valueOf(request.getSecurityCode()).getBytes(StandardCharsets.US_ASCII))) {
            return reject(form, card, "Security code does not match", INVALID_CARD);
        }

        BankAccount account = card.getAccount();
        if (!account.getCurrency().equals(form.getCurrency())) {
            // reserve() ne gleda valutu: bez ove provere 10 EUR bi se skinulo kao 10 RSD.
            return reject(form, card, "Card account currency " + account.getCurrency() + " differs from "
                    + form.getCurrency(), "Card cannot be used for payments in " + form.getCurrency());
        }

        // 6: rezervacija, forma USED, transakcija i callback (ili FAILED "Insufficient funds").
        return paymentProcessingService.complete(form, account, card);
    }

    /** Trosi formu (FAILED + callback); tacan razlog ide u bazu i log, kupac vidi shownMessage. */
    private PaymentResultDTO reject(PaymentForm form, Card card, String internalReason, String shownMessage) {
        log.info("Card payment {} rejected: {} (card ****{})", form.getPaymentId(), internalReason,
                card != null ? card.getPanLast4() : "????");
        PaymentResultDTO failed = paymentProcessingService.fail(form, card != null ? card.getAccount() : null, card,
                internalReason);
        return new PaymentResultDTO(failed.paymentId(), failed.transactionId(), failed.status(), failed.amount(),
                failed.currency(), shownMessage);
    }

    /** Lunova formula: od poslednje cifre, svaka druga se udvostruci (pa -9 ako je > 9); zbir deljiv sa 10. */
    static boolean luhnValid(String digits) {
        int sum = 0;
        boolean doubleIt = false;
        for (int i = digits.length() - 1; i >= 0; i--) {
            int d = digits.charAt(i) - '0';
            if (d < 0 || d > 9) {
                return false;
            }
            if (doubleIt) {
                d *= 2;
                if (d > 9) {
                    d -= 9;
                }
            }
            sum += d;
            doubleIt = !doubleIt;
        }
        return sum % 10 == 0;
    }

    /** "MM/YY" -> YearMonth(20YY, MM); prazno ako mesec nije 1-12. Oblik je vec proveren u CardPaymentRequest. */
    static Optional<YearMonth> parseExpiry(String expiry) {
        if (expiry == null || !expiry.matches("\\d{2}/\\d{2}")) {
            return Optional.empty();
        }
        int month = Integer.parseInt(expiry.substring(0, 2));
        int year = 2000 + Integer.parseInt(expiry.substring(3));
        return month >= 1 && month <= 12 ? Optional.of(YearMonth.of(year, month)) : Optional.empty();
    }

    /** Ime kao na kartici: bez razlike u velikim slovima i visku razmaka. */
    static String normalizeName(String name) {
        return name == null ? "" : name.trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
    }
}
