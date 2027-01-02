package rs.sep.plugin.crypto.service;

public sealed class RefundException extends RuntimeException {

    private RefundException(String message, Throwable cause) {
        super(message, cause);
    }

    public static final class NotFound extends RefundException {
        public NotFound() {
            super("Attempt not found", null);
        }
    }

    public static final class NotRefundable extends RefundException {
        public NotRefundable(String message) {
            super(message, null);
        }
    }

    public static final class Unavailable extends RefundException {
        public Unavailable(String message) {
            super(message, null);
        }

        public Unavailable(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
