package rs.sep.bank.card;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Ono sto stranica za karticu prikazuje o formi. Iznos dolazi samo iz baze, nikad iz zahteva.
 *
 * @param returnUrl kuda dugme "Back to merchant" vodi kupca posle placanja (checkout PSP-a);
 *                  null ako ga PSP nije poslao ili nije http(s)
 */
public record CardFormView(
        String paymentId,
        String merchantName,
        BigDecimal amount,
        String currency,
        Instant expiresAt,
        State state,
        String returnUrl
) {

    public enum State {
        PAYABLE,
        USED,
        EXPIRED
    }

    public boolean payable() {
        return state == State.PAYABLE;
    }
}
