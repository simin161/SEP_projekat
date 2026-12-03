package rs.sep.bank.card;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rs.sep.bank.dto.PaymentResultDTO;
import rs.sep.bank.exception.PaymentException;
import rs.sep.bank.repository.PaymentFormRepository;
import rs.sep.bank.service.PaymentProcessingService;

import java.time.Clock;

/**
 * Korak 4 za karticu: provera kartice i placanje.
 *
 * TODO(student 2): implementirati pay(). Redosled:
 *  1. forma = paymentFormRepository.findById(paymentId), inace PaymentException("Payment not found")
 *  2. paymentProcessingService.checkForm(forma, PaymentMethod.CARD)
 *  3. Lunova formula nad request.digitsOnlyPan(), mesec 1-12, kartica nije istekla (MM/YY prema clock-u)
 *  4. kartica = cardRepository.findByPanHash(cardCrypto.panHash(pan)); mora biti ACTIVE,
 *     ime, mesec i godina isteka moraju da se poklope
 *  5. CVV: cardCrypto.cvv(pan, mesec, godina, card.getServiceCode()) uporediti sa unetim
 *     (MessageDigest.isEqual, ne equals)
 *  6. return paymentProcessingService.complete(forma, card.getAccount(), card)
 *  Za neuspeh u 3-5: forma mora da se potrosi (jedan pokusaj, spec. 4.d), pa ceka se
 *  PaymentProcessingService.fail(...) od studenta 4.
 */
@Service
@RequiredArgsConstructor
public class CardPaymentService {

    private final PaymentFormRepository paymentFormRepository;
    private final PaymentProcessingService paymentProcessingService;
    private final CardRepository cardRepository;
    private final CardCrypto cardCrypto;
    private final Clock clock;

    @Transactional
    public PaymentResultDTO pay(String paymentId, CardPaymentRequest request) {
        throw new PaymentException("Card payment is not implemented yet");
    }
}
