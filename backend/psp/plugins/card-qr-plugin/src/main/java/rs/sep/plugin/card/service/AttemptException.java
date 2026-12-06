package rs.sep.plugin.card.service;

/**
 * Greske pravljenja pokusaja; kontroler ih prevodi u HTTP kodove iz ugovora (sekcija 1.4).
 * Poruka ide kupcu/PSP-u, pa ne sme da sadrzi detalje iz banke.
 */
public sealed class AttemptException extends RuntimeException {

    private AttemptException(String message, Throwable cause) {
        super(message, cause);
    }

    /** 409: isti attemptId, drugaciji podaci. */
    public static final class Conflict extends AttemptException {
        public Conflict() {
            super("Attempt already exists with different data", null);
        }
    }

    /** 422: banka je odbila zahtev (nepoznat prodavac, nema kursa...). Pokusaj je FAILED. */
    public static final class RejectedByBank extends AttemptException {
        public RejectedByBank() {
            super("Rejected by bank", null);
        }
    }

    /** 502: banka nije odgovorila ili je vratila 5xx. Pokusaj je ERROR, PSP sme da ponovi isti attemptId. */
    public static final class BankUnavailable extends AttemptException {
        public BankUnavailable(Throwable cause) {
            super("Bank unavailable", cause);
        }
    }
}
