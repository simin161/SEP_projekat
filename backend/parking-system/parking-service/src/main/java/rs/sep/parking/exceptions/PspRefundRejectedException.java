package rs.sep.parking.exceptions;

/**
 * PSP je odbio refundaciju (404 nepoznato placanje, 409 nije naplaceno). Ponavljanje istog zahteva
 * nece pomoci odmah; porudzbina ostaje REFUND_REQUIRED da je pogleda covek.
 */
public class PspRefundRejectedException extends RuntimeException {
    public PspRefundRejectedException(String message) {
        super(message);
    }
}
