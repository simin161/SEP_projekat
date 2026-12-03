package rs.sep.parking.exceptions;

/** Mapped to 400: a correctly signed webhook whose body is malformed. Retrying the same body cannot help. */
public class InvalidWebhookPayloadException extends RuntimeException {

    public InvalidWebhookPayloadException(String reason) {
        super(reason);
    }

    public InvalidWebhookPayloadException(String reason, Throwable cause) {
        super(reason, cause);
    }
}
