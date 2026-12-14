package rs.sep.bank.refund;

/** Ishodi refundacije koje kontroler pretvara u HTTP status. */
public abstract class RefundException extends RuntimeException {

    protected RefundException(String message) {
        super(message);
    }

    /** Nema takvog prodavca ili placanja (404). */
    public static class NotFound extends RefundException {
        public NotFound(String message) {
            super(message);
        }
    }

    /** Placanje postoji, ali novac nije skinut (neuspelo, isteklo, jos traje) (409). */
    public static class NotRefundable extends RefundException {
        public NotRefundable(String message) {
            super(message);
        }
    }
}
