package rs.sep.bank.exception;

public class QrPaymentException extends RuntimeException {

    public QrPaymentException(String message) {
        super(message);
    }
}