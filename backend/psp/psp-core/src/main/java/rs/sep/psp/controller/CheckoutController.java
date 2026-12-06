package rs.sep.psp.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClientException;
import rs.sep.psp.dto.response.CheckoutResponseDTO;
import rs.sep.psp.dto.response.PluginAttemptResponseDTO;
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

    @PostMapping("/{paymentId}/attempts")
    public ResponseEntity<?> payWith(@PathVariable UUID paymentId, @RequestParam String method) {
        try {
            Optional<PluginAttemptResponseDTO> result = paymentService.payWith(paymentId, method);
            if (result.isEmpty()) {
                return problem(HttpStatus.CONFLICT, "Payment is not pending");
            }
            return ResponseEntity.ok(result.get());
        } catch (IllegalArgumentException e) {
            return problem(HttpStatus.BAD_REQUEST, "Method not available");
        } catch (RestClientException e) {
            return problem(HttpStatus.BAD_GATEWAY, "Payment method unavailable");
        }
    }

    private ResponseEntity<ProblemDetail> problem(HttpStatus status, String detail) {
        return ResponseEntity.status(status).body(ProblemDetail.forStatusAndDetail(status, detail));
    }
}