package rs.sep.psp.controller;

import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import rs.sep.psp.dto.request.CreatePaymentRequestDTO;
import rs.sep.psp.model.Merchant;
import rs.sep.psp.security.MerchantSignature;
import rs.sep.psp.service.PaymentService;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.util.Optional;

@RestController
@RequestMapping("/api/v1/payments")
@RequiredArgsConstructor
public class PaymentController {

    private static final String PATH = "/api/v1/payments";

    private final PaymentService paymentService;
    private final MerchantSignature merchantSignature;
    private final JsonMapper jsonMapper;
    private final Validator validator;

    @PostMapping
    public ResponseEntity<?> create(@RequestBody String body,
                                    @RequestHeader(value = "X-Merchant-Id", required = false) String merchantId,
                                    @RequestHeader(value = "X-Timestamp", required = false) String timestamp,
                                    @RequestHeader(value = "X-Nonce", required = false) String nonce,
                                    @RequestHeader(value = "X-Signature", required = false) String signature) {
        Optional<Merchant> merchant = paymentService.findActiveMerchant(merchantId);
        if (merchant.isEmpty()) {
            return problem(HttpStatus.UNAUTHORIZED, "Invalid signature");
        }

        //provera za hmac
        //api key(secret) je ovde kljuc za hash
        String secret = paymentService.secretOf(merchant.get());
        if (!merchantSignature.isValid(secret, PATH, timestamp, nonce, signature, body)) {
            return problem(HttpStatus.UNAUTHORIZED, "Invalid signature");
        }

        CreatePaymentRequestDTO request;
        try {
            request = jsonMapper.readValue(body, CreatePaymentRequestDTO.class);
        } catch (JacksonException ex) {
            return problem(HttpStatus.BAD_REQUEST, "Invalid request body");
        }
        if (!validator.validate(request).isEmpty()) {
            return problem(HttpStatus.BAD_REQUEST, "Invalid request fields");
        }

        return ResponseEntity.status(HttpStatus.CREATED).body(paymentService.create(merchant.get(), request));
    }

    private ResponseEntity<ProblemDetail> problem(HttpStatus status, String detail) {
        return ResponseEntity.status(status).body(ProblemDetail.forStatusAndDetail(status, detail));
    }
}