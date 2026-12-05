package rs.sep.parking.exceptions;

/**
 * Mapped to 401. The message says what failed and is for the server log only;
 * the caller always gets the same generic answer.
 */
public class InvalidWebhookSignatureException extends RuntimeException {

    public InvalidWebhookSignatureException(String reason) {
        super(reason);
    }
}
