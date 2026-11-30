package rs.sep.psp.exception;

import org.springframework.http.HttpStatus;

public class InvalidCredentialsException extends ApiException {

    public InvalidCredentialsException() {
        super(HttpStatus.UNAUTHORIZED, "auth.invalidCredentials", "Email or password is incorrect");
    }
}
