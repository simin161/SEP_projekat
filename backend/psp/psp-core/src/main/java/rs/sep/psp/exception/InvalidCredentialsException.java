package rs.sep.psp.exception;

import org.springframework.http.HttpStatus;

public class InvalidCredentialsException extends ApiException {

    public InvalidCredentialsException() {
        this("auth.invalidCredentials", "Email or password is incorrect");
    }

    public InvalidCredentialsException(String code, String message) {
        super(HttpStatus.UNAUTHORIZED, code, message);
    }
}
