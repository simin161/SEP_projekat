package rs.sep.psp.exception;

import org.springframework.http.HttpStatus;

public class ForbiddenException extends ApiException {

    public ForbiddenException(String code, String message) {
        super(HttpStatus.FORBIDDEN, code, message);
    }

    public static ForbiddenException merchantSuspended() {
        return new ForbiddenException("merchant.suspended", "This merchant account is suspended");
    }
}
