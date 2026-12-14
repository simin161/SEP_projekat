package rs.sep.plugin.card.bank;

import java.time.Instant;

/** Pozivi plug-ina prema banci. Iza interfejsa da bi u testovima mogao da se zameni. */
public interface BankClient {

    /** Korak 3: banka pravi formu i vraca PAYMENT_ID i PAYMENT_URL (ili QR). */
    BankCreateFormResponse createForm(BankCreateFormRequest request);

    /**
     * Status u banci po MERCHANT_ID + STAN + PSP_TIMESTAMP: potvrda callback-a i reconciler.
     * Nepoznata forma = HttpClientErrorException.NotFound.
     */
    BankPaymentResult status(String merchantId, long stan, Instant pspTimestamp);

    /**
     * Refundacija: banka vraca rezervisan novac kupcu. Placanje se trazi istim kljucem kao status.
     * Idempotentno: ponovljen poziv vraca istu refundaciju. 404 = nepoznato placanje,
     * 409 = placanje nije naplaceno (HttpClientErrorException.NotFound / Conflict).
     */
    BankRefundResult refund(String merchantId, long stan, Instant pspTimestamp);
}
