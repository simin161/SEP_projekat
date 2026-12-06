package rs.sep.psp.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import rs.sep.psp.dto.response.CheckoutResponseDTO;
import rs.sep.psp.service.PaymentService;

import java.util.Optional;
import java.util.UUID;

@RestController
@RequestMapping("/api/checkout")
@RequiredArgsConstructor
public class CheckoutController {

    private final PaymentService paymentService;

    @GetMapping("/{paymentId}")
    public ResponseEntity<?> get(@PathVariable UUID paymentId) {
        Optional<CheckoutResponseDTO> checkout = paymentService.getCheckout(paymentId);
        if (checkout.isEmpty()) {
            HttpStatus status = HttpStatus.NOT_FOUND;
            return ResponseEntity.status(status).body(ProblemDetail.forStatusAndDetail(status, "Payment not found"));
        }
        return ResponseEntity.ok(checkout.get());
    }
}