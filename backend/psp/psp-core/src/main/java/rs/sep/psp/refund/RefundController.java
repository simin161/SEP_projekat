package rs.sep.psp.refund;

import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import rs.sep.psp.model.Merchant;
import rs.sep.psp.security.MerchantSignature;
import rs.sep.psp.service.PaymentService;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.util.Optional;

/**
 * Prodavac -> PSP: {@code POST /api/v1/refunds}. Autentikacija ista kao za pravljenje placanja
 * (X-Merchant-Id + HMAC potpis API kljucem prodavca).
 *
 * <p>200 = novac vracen (i kad je vec bio), 404 = nepoznato placanje, 409 = nije naplaceno,
 * 502 = plug-in/banka ne odgovaraju (prodavac ponavlja isti zahtev).
 */
@RestController
@RequiredArgsConstructor
public class RefundController {

    static final String PATH = "/api/v1/refunds";

    private final PaymentService paymentService;
    private final MerchantSignature merchantSignature;
    private final RefundService refundService;
    private final JsonMapper jsonMapper;
    private final Validator validator;

    @PostMapping(PATH)
    public ResponseEntity<?> refund(@RequestBody String body,
                                    @RequestHeader(value = "X-Merchant-Id", required = false) String merchantId,
                                    @RequestHeader(value = "X-Timestamp", required = false) String timestamp,
                                    @RequestHeader(value = "X-Nonce", required = false) String nonce,
                                    @RequestHeader(value = "X-Signature", required = false) String signature) {
        Optional<Merchant> merchant = paymentService.findActiveMerchant(merchantId);
        if (merchant.isEmpty()
                || !merchantSignature.isValid(paymentService.secretOf(merchant.get()), PATH, timestamp, nonce,
                signature, body)) {
            return problem(HttpStatus.UNAUTHORIZED, "Invalid signature");
        }

        MerchantRefundRequest request;
        try {
            request = jsonMapper.readValue(body, MerchantRefundRequest.class);
        } catch (JacksonException e) {
            return problem(HttpStatus.BAD_REQUEST, "Invalid request body");
        }
        if (!validator.validate(request).isEmpty()) {
            return problem(HttpStatus.BAD_REQUEST, "Invalid request fields");
        }

        try {
            return ResponseEntity.ok(refundService.refund(merchant.get(), request));
        } catch (RefundException.NotFound e) {
            return problem(HttpStatus.NOT_FOUND, e.getMessage());
        } catch (RefundException.NotRefundable e) {
            return problem(HttpStatus.CONFLICT, e.getMessage());
        } catch (RefundException.Unavailable e) {
            return problem(HttpStatus.BAD_GATEWAY, e.getMessage());
        }
    }

    private static ResponseEntity<ProblemDetail> problem(HttpStatus status, String detail) {
        return ResponseEntity.status(status).body(ProblemDetail.forStatusAndDetail(status, detail));
    }
}
