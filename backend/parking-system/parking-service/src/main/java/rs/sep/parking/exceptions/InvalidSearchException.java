package rs.sep.parking.exceptions;

public class InvalidSearchException extends RuntimeException {
    public InvalidSearchException(String message) {
        super(message);
    }

    public InvalidSearchException(String fieldName, String message) {
        super (fieldName + " " + message);
    }
}
