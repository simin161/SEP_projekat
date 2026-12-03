package rs.sep.bank.form;

import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import rs.sep.bank.dto.CreatePaymentFormRequestDTO;
import rs.sep.bank.exception.InvalidSignatureException;
import rs.sep.bank.exception.PaymentException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;


@RestController
@RequestMapping("/api/psp/payment-forms")
@RequiredArgsConstructor
public class PaymentFormController {

    private final PaymentFormService paymentFormService;
    private final PspSignatureVerifier signatureVerifier;
    private final JsonMapper jsonMapper;
    private final Validator validator;

    @PostMapping
    public ResponseEntity<?> create(@RequestBody String body,
                                    @RequestHeader(value = "X-Timestamp", required = false) String timestamp,
                                    @RequestHeader(value = "X-Signature", required = false) String signature) {
        try {
            signatureVerifier.verify(timestamp, signature, body);
        } catch (InvalidSignatureException ex) {
            return problem(HttpStatus.UNAUTHORIZED, ex.getMessage());
        }

        CreatePaymentFormRequestDTO request;
        try {
            request = jsonMapper.readValue(body, CreatePaymentFormRequestDTO.class);
        } catch (JacksonException ex) {
            return problem(HttpStatus.BAD_REQUEST, "Invalid request body");
        }
        if (!validator.validate(request).isEmpty()) {
            return problem(HttpStatus.BAD_REQUEST, "Invalid request fields");
        }

        try {
            return ResponseEntity.status(HttpStatus.CREATED).body(paymentFormService.create(request));
        } catch (PaymentException ex) {
            return problem(HttpStatus.BAD_REQUEST, ex.getMessage());
        }
    }

    private ResponseEntity<ProblemDetail> problem(HttpStatus status, String detail) {
        return ResponseEntity.status(status).body(ProblemDetail.forStatusAndDetail(status, detail));
    }
}