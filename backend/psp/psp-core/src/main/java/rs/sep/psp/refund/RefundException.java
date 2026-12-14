package rs.sep.psp.refund;

/** Ishodi refundacije koje kontroler pretvara u HTTP status. */
public sealed class RefundException extends RuntimeException {

    private RefundException(String message, Throwable cause) {
        super(message, cause);
    }

    /** 404: nema takvog placanja kod ovog prodavca (ili ne odgovara porudzbini). */
    public static final class NotFound extends RefundException {
        public NotFound() {
            super("Payment not found", null);
        }
    }

    /** 409: placanje nije naplaceno, pa nema sta da se vrati. */
    public static final class NotRefundable extends RefundException {
        public NotRefundable() {
            super("Payment was not charged", null);
        }
    }

    /** 502: plug-in ili banka ne odgovaraju. Refundacija ostaje PENDING, prodavac ponavlja isti zahtev. */
    public static final class Unavailable extends RefundException {
        public Unavailable(Throwable cause) {
            super("Payment provider unavailable", cause);
        }
    }
}
