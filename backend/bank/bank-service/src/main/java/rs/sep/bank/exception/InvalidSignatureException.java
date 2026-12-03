package rs.sep.bank.exception;

public class InvalidSignatureException extends RuntimeException {

    public InvalidSignatureException() {
        super("Invalid signature");
    }
}