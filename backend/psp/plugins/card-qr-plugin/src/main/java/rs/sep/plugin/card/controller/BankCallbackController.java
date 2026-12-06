package rs.sep.plugin.card.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import rs.sep.plugin.card.bank.BankPaymentResult;
import rs.sep.plugin.card.service.CallbackService;

/**
 * Banka -> plug-in: rezultat placanja (banka-api-za-plugin.md, sekcija 4). Banka ne ponavlja callback
 * i samo loguje ne-2xx odgovor, pa je odgovor tu uglavnom informativan; propusten ishod hvata reconciler.
 */
@RestController
@RequiredArgsConstructor
public class BankCallbackController {

    static final String PATH = "/api/v1/bank/callbacks";

    private final CallbackService callbackService;

    @PostMapping(PATH)
    public ResponseEntity<?> callback(@RequestBody BankPaymentResult callback) {
        if (callback.merchantId() == null || callback.pspTimestamp() == null) {
            return problem(HttpStatus.BAD_REQUEST, "Invalid request fields");
        }
        try {
            return callbackService.handle(callback)
                    .<ResponseEntity<?>>map(result -> ResponseEntity.ok().build())
                    .orElseGet(() -> problem(HttpStatus.NOT_FOUND, "Payment not found"));
        } catch (CallbackService.BankUnavailable e) {
            return problem(HttpStatus.BAD_GATEWAY, e.getMessage());
        }
    }

    private static ResponseEntity<ProblemDetail> problem(HttpStatus status, String detail) {
        return ResponseEntity.status(status).body(ProblemDetail.forStatusAndDetail(status, detail));
    }
}
