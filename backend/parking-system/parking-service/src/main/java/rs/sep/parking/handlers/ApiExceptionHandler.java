package rs.sep.parking.handlers;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import rs.sep.parking.exceptions.DuplicateFoundException;
import rs.sep.parking.exceptions.InvalidSearchException;
import rs.sep.parking.exceptions.InvalidWebhookPayloadException;
import rs.sep.parking.exceptions.InvalidWebhookSignatureException;
import rs.sep.parking.exceptions.NotFoundException;
import rs.sep.parking.exceptions.PspUnavailableException;
import rs.sep.parking.exceptions.RuleViolationException;

import java.util.List;

@Slf4j
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(NotFoundException.class)
    ProblemDetail notFound(NotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(DuplicateFoundException.class)
    ProblemDetail conflict(DuplicateFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    }

    @ExceptionHandler(BadCredentialsException.class)
    ProblemDetail badCredentials(BadCredentialsException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, e.getMessage());
    }


    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail invalidRequest(MethodArgumentNotValidException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Request validation failed");
        List<FieldViolation> errors = e.getBindingResult().getFieldErrors().stream()
                .map(error -> new FieldViolation(error.getField(), error.getDefaultMessage()))
                .toList();
        problem.setProperty("errors", errors);
        return problem;
    }

    @ExceptionHandler(InvalidSearchException.class)
    ProblemDetail badRequest(InvalidSearchException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(RuleViolationException.class)
    ProblemDetail ruleViolation(RuleViolationException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
        problem.setProperty("code", e.getCode());
        return problem;
    }

    /** Generic text on purpose: the PSP's own error details are never passed to the driver. */
    @ExceptionHandler(PspUnavailableException.class)
    ProblemDetail pspUnavailable(PspUnavailableException e) {
        log.warn("Payment could not be started: {}{}", e.getMessage(),
                e.getCause() == null ? "" : " (" + e.getCause().getClass().getSimpleName() + ")");
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "Payment service is temporarily unavailable. Please try again.");
    }

    /** One generic answer whatever failed; the specific reason goes to the log only. */
    @ExceptionHandler(InvalidWebhookSignatureException.class)
    ProblemDetail invalidWebhookSignature(InvalidWebhookSignatureException e) {
        log.warn("Rejected webhook: {}", e.getMessage());
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "Invalid webhook signature.");
    }

    @ExceptionHandler(InvalidWebhookPayloadException.class)
    ProblemDetail invalidWebhookPayload(InvalidWebhookPayloadException e) {
        log.warn("Rejected webhook payload: {}", e.getMessage());
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    record FieldViolation(String field, String message) {
    }
}
