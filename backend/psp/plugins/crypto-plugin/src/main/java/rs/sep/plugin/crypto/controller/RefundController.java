package rs.sep.plugin.crypto.controller;

import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import rs.sep.plugin.crypto.dto.RefundRequest;
import rs.sep.plugin.crypto.security.HmacSigner;
import rs.sep.plugin.crypto.security.PspRequestVerifier;
import rs.sep.plugin.crypto.service.RefundException;
import rs.sep.plugin.crypto.service.RefundService;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Slf4j
@RestController
@RequestMapping(RefundController.PATH)
@RequiredArgsConstructor
public class RefundController {

    static final String PATH = "/api/v1/refunds";

    private final PspRequestVerifier verifier;
    private final RefundService refundService;
    private final JsonMapper jsonMapper;
    private final Validator validator;

    @PostMapping
    public ResponseEntity<?> refund(
            @RequestBody String body,
            @RequestHeader(value = HmacSigner.TIMESTAMP_HEADER, required = false) String timestamp,
            @RequestHeader(value = HmacSigner.SIGNATURE_HEADER, required = false) String signature) {
        if (!verifier.isValid("POST", PATH, timestamp, signature, body)) {
            return problem(HttpStatus.UNAUTHORIZED, "Invalid signature");
        }

        RefundRequest request;
        try {
            request = jsonMapper.readValue(body, RefundRequest.class);
        } catch (JacksonException e) {
            return problem(HttpStatus.BAD_REQUEST, "Invalid request body");
        }
        if (!validator.validate(request).isEmpty()) {
            return problem(HttpStatus.BAD_REQUEST, "Invalid request fields");
        }

        try {
            return ResponseEntity.ok(refundService.refund(request));
        } catch (RefundException.NotFound e) {
            return problem(HttpStatus.NOT_FOUND, e.getMessage());
        } catch (RefundException.NotRefundable e) {
            return problem(HttpStatus.CONFLICT, e.getMessage());
        } catch (RefundException.Unavailable e) {
            log.warn("Attempt {} not refunded: {}", request.attemptId(), e.getMessage());
            return problem(HttpStatus.BAD_GATEWAY, e.getMessage());
        }
    }

    private static ResponseEntity<ProblemDetail> problem(HttpStatus status, String detail) {
        return ResponseEntity.status(status).body(ProblemDetail.forStatusAndDetail(status, detail));
    }
}
