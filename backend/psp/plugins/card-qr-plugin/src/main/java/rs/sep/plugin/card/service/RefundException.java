package rs.sep.plugin.card.service;

/** Greske refundacije; kontroler ih prevodi u HTTP kodove. Poruke ne sadrze detalje iz banke. */
public sealed class RefundException extends RuntimeException {

    private RefundException(String message, Throwable cause) {
        super(message, cause);
    }

    /** 404: plug-in ne zna za taj pokusaj. */
    public static final class NotFound extends RefundException {
        public NotFound() {
            super("Attempt not found", null);
        }
    }

    /** 409: pokusaj nije uspeo (ili ga banka nije naplatila), pa nema sta da se vrati. */
    public static final class NotRefundable extends RefundException {
        public NotRefundable() {
            super("Attempt was not charged", null);
        }
    }

    /** 502: banka nije odgovorila. Refundacija ostaje PENDING; PSP sme da ponovi isti zahtev. */
    public static final class BankUnavailable extends RefundException {
        public BankUnavailable(Throwable cause) {
            super("Bank unavailable", cause);
        }
    }
}
