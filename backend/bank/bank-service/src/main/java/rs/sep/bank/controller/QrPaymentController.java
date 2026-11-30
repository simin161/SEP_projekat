package rs.sep.bank.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import rs.sep.bank.dto.QrCheckRequestDTO;
import rs.sep.bank.exception.QrPaymentException;
import rs.sep.bank.service.QrPaymentService;

import java.util.UUID;

@RestController
@RequestMapping("/api/mobile/payments/qr")
@RequiredArgsConstructor
public class QrPaymentController {

    private final QrPaymentService qrPaymentService;

    @PostMapping("/check")
    public ResponseEntity<?> check(@Valid @RequestBody QrCheckRequestDTO request) {
        try {
            return ResponseEntity.ok(qrPaymentService.check(request.qrText()));
        } catch (QrPaymentException ex) {
            return ResponseEntity.badRequest()
                    .body(ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage()));
        }
    }

    @PostMapping("/pay")
    public ResponseEntity<?> pay(@Valid @RequestBody QrCheckRequestDTO request,
                                 @AuthenticationPrincipal Jwt jwt) {
        try {
            UUID customerId = UUID.fromString(jwt.getSubject());
            return ResponseEntity.ok(qrPaymentService.pay(request.qrText(), customerId));
        } catch (QrPaymentException ex) {
            return ResponseEntity.badRequest()
                    .body(ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage()));
        }
    }
}