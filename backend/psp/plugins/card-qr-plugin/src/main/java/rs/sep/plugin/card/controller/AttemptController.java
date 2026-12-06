package rs.sep.plugin.card.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import rs.sep.plugin.card.dto.InitiateAttemptRequest;
import rs.sep.plugin.card.security.HmacSigner;
import rs.sep.plugin.card.security.PspRequestVerifier;
import rs.sep.plugin.card.service.AttemptException;
import rs.sep.plugin.card.service.AttemptService;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.util.UUID;

/**
 * PSP core -> plug-in (docs/student2/plugin-psp-ugovor.md, sekcije 1 i 4).
 *
 * <p>Telo se prima kao String: potpis se proverava nad tacnim bajtovima koji su stigli, tek onda se
 * parsira JSON (isti obrazac kao PaymentFormController u banci).
 */
@RestController
@RequestMapping(AttemptController.PATH)
@RequiredArgsConstructor
public class AttemptController {

    static final String PATH = "/api/v1/attempts";

    private final PspRequestVerifier verifier;
    private final AttemptService attemptService;
    private final JsonMapper jsonMapper;
    private final Validator validator;

    @PostMapping
    public ResponseEntity<?> initiate(@RequestBody String body,
                                      @RequestHeader(value = HmacSigner.TIMESTAMP_HEADER, required = false) String timestamp,
                                      @RequestHeader(value = HmacSigner.SIGNATURE_HEADER, required = false) String signature) {
        if (!verifier.isValid("POST", PATH, timestamp, signature, body)) {
            return problem(HttpStatus.UNAUTHORIZED, "Invalid signature");
        }

        InitiateAttemptRequest request;
        try {
            request = jsonMapper.readValue(body, InitiateAttemptRequest.class);
        } catch (JacksonException e) {
            return problem(HttpStatus.BAD_REQUEST, "Invalid request body");
        }
        if (!validator.validate(request).isEmpty()) {
            return problem(HttpStatus.BAD_REQUEST, "Invalid request fields");
        }

        try {
            AttemptService.Outcome outcome = attemptService.initiate(request);
            return ResponseEntity.status(outcome.created() ? HttpStatus.CREATED : HttpStatus.OK)
                    .body(outcome.response());
        } catch (AttemptException.Conflict e) {
            return problem(HttpStatus.CONFLICT, e.getMessage());
        } catch (AttemptException.RejectedByBank e) {
            return problem(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
        } catch (AttemptException.BankUnavailable e) {
            return problem(HttpStatus.BAD_GATEWAY, e.getMessage());
        }
    }

    @GetMapping("/{attemptId}")
    public ResponseEntity<?> status(@PathVariable UUID attemptId, HttpServletRequest http,
                                    @RequestHeader(value = HmacSigner.TIMESTAMP_HEADER, required = false) String timestamp,
                                    @RequestHeader(value = HmacSigner.SIGNATURE_HEADER, required = false) String signature) {
        // Putanja tacno kako je stigla (npr. velika slova u UUID-u), jer je PSP potpisao bas nju.
        if (!verifier.isValid("GET", http.getRequestURI(), timestamp, signature, "")) {
            return problem(HttpStatus.UNAUTHORIZED, "Invalid signature");
        }
        return attemptService.find(attemptId)
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> problem(HttpStatus.NOT_FOUND, "Attempt not found"));
    }

    private static ResponseEntity<ProblemDetail> problem(HttpStatus status, String detail) {
        return ResponseEntity.status(status).body(ProblemDetail.forStatusAndDetail(status, detail));
    }
}
