package rs.sep.bank.form;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import rs.sep.bank.dto.CreatePaymentFormRequestDTO;
import rs.sep.bank.exception.PaymentException;

@RestController
@RequestMapping("/api/psp/payment-forms")
@RequiredArgsConstructor
public class PaymentFormController {

    private final PaymentFormService paymentFormService;

    @PostMapping
    public ResponseEntity<?> create(@Valid @RequestBody CreatePaymentFormRequestDTO request) {
        try {
            return ResponseEntity.status(HttpStatus.CREATED).body(paymentFormService.create(request));
        } catch (PaymentException ex) {
            return ResponseEntity.badRequest()
                    .body(ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage()));
        }
    }
}