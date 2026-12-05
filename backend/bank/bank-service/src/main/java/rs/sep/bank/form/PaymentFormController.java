package rs.sep.bank.form;

import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import rs.sep.bank.dto.CreatePaymentFormRequestDTO;
import rs.sep.bank.dto.PaymentCallbackDTO;
import rs.sep.bank.dto.PaymentStatusRequestDTO;
import rs.sep.bank.exception.InvalidSignatureException;
import rs.sep.bank.exception.PaymentException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.util.Optional;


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
            signatureVerifier.verify("/api/psp/payment-forms", timestamp, signature, body);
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

    @PostMapping("/status")
    public ResponseEntity<?> status(@RequestBody String body,
                                    @RequestHeader(value = "X-Timestamp", required = false) String timestamp,
                                    @RequestHeader(value = "X-Signature", required = false) String signature) {
        try {
            signatureVerifier.verify("/api/psp/payment-forms/status", timestamp, signature, body);
        } catch (InvalidSignatureException ex) {
            return problem(HttpStatus.UNAUTHORIZED, ex.getMessage());
        }

        PaymentStatusRequestDTO request;
        try {
            request = jsonMapper.readValue(body, PaymentStatusRequestDTO.class);
        } catch (JacksonException ex) {
            return problem(HttpStatus.BAD_REQUEST, "Invalid request body");
        }
        if (!validator.validate(request).isEmpty()) {
            return problem(HttpStatus.BAD_REQUEST, "Invalid request fields");
        }

        Optional<PaymentCallbackDTO> result = paymentFormService.status(request);
        if (result.isEmpty()) {
            return problem(HttpStatus.NOT_FOUND, "Payment not found");
        }
        return ResponseEntity.ok(result.get());
    }

    private ResponseEntity<ProblemDetail> problem(HttpStatus status, String detail) {
        return ResponseEntity.status(status).body(ProblemDetail.forStatusAndDetail(status, detail));
    }
}