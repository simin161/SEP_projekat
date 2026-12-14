package rs.sep.plugin.card.controller;

import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import rs.sep.plugin.card.dto.RefundRequest;
import rs.sep.plugin.card.security.HmacSigner;
import rs.sep.plugin.card.security.PspRequestVerifier;
import rs.sep.plugin.card.service.RefundException;
import rs.sep.plugin.card.service.RefundService;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * PSP core -> plug-in: {@code POST /api/v1/refunds}, potpisan istim kljucem kao /api/v1/attempts.
 *
 * <p>200 = novac vracen (i kad je vec bio vracen), 404 = nepoznat pokusaj, 409 = pokusaj nije naplacen,
 * 502 = banka ne odgovara (PSP ponavlja isti zahtev).
 */
@RestController
@RequiredArgsConstructor
public class RefundController {

    static final String PATH = "/api/v1/refunds";

    private final PspRequestVerifier verifier;
    private final RefundService refundService;
    private final JsonMapper jsonMapper;
    private final Validator validator;

    @PostMapping(PATH)
    public ResponseEntity<?> refund(@RequestBody String body,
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
        } catch (RefundException.BankUnavailable e) {
            return problem(HttpStatus.BAD_GATEWAY, e.getMessage());
        }
    }

    private static ResponseEntity<ProblemDetail> problem(HttpStatus status, String detail) {
        return ResponseEntity.status(status).body(ProblemDetail.forStatusAndDetail(status, detail));
    }
}
