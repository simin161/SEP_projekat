package rs.sep.bank.refund;

import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import rs.sep.bank.exception.InvalidSignatureException;
import rs.sep.bank.form.PspSignatureVerifier;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Plug-in -> banka: {@code POST /api/psp/refunds}, potpisan istim HMAC kljucem kao pravljenje forme.
 * Telo se prima kao String da bi se potpis proverio nad tacnim bajtovima, pa tek onda parsirao JSON.
 *
 * <p>200 = novac vracen (i kad je vec bio vracen ranije), 404 = nepoznato placanje,
 * 409 = placanje nije naplaceno, pa nema sta da se vrati.
 */
@RestController
@RequiredArgsConstructor
public class RefundController {

    static final String PATH = "/api/psp/refunds";

    private final RefundService refundService;
    private final PspSignatureVerifier signatureVerifier;
    private final JsonMapper jsonMapper;
    private final Validator validator;

    @PostMapping(PATH)
    public ResponseEntity<?> refund(@RequestBody String body,
                                    @RequestHeader(value = "X-Timestamp", required = false) String timestamp,
                                    @RequestHeader(value = "X-Signature", required = false) String signature) {
        try {
            signatureVerifier.verify(PATH, timestamp, signature, body);
        } catch (InvalidSignatureException ex) {
            return problem(HttpStatus.UNAUTHORIZED, "Invalid signature");
        }
        RefundRequest request;
        try {
            request = jsonMapper.readValue(body, RefundRequest.class);
        } catch (JacksonException ex) {
            return problem(HttpStatus.BAD_REQUEST, "Invalid request body");
        }
        if (!validator.validate(request).isEmpty()) {
            return problem(HttpStatus.BAD_REQUEST, "Invalid request fields");
        }
        try {
            return ResponseEntity.ok(refundService.refund(request));
        } catch (RefundException.NotFound ex) {
            return problem(HttpStatus.NOT_FOUND, ex.getMessage());
        } catch (RefundException.NotRefundable ex) {
            return problem(HttpStatus.CONFLICT, ex.getMessage());
        }
    }

    private static ResponseEntity<ProblemDetail> problem(HttpStatus status, String detail) {
        return ResponseEntity.status(status).body(ProblemDetail.forStatusAndDetail(status, detail));
    }
}
