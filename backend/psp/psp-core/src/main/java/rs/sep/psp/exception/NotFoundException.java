package rs.sep.psp.exception;

import org.springframework.http.HttpStatus;

public class NotFoundException extends ApiException {

    public NotFoundException(String entity) {
        super(HttpStatus.NOT_FOUND, entity + ".notFound", entity + " not found");
    }
}
