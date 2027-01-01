package rs.sep.plugin.crypto.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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
import rs.sep.plugin.crypto.dto.InitiateAttemptRequest;
import rs.sep.plugin.crypto.price.PriceUnavailableException;
import rs.sep.plugin.crypto.security.HmacSigner;
import rs.sep.plugin.crypto.security.PspRequestVerifier;
import rs.sep.plugin.crypto.service.AttemptException;
import rs.sep.plugin.crypto.service.AttemptService;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.util.UUID;

@Slf4j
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
    public ResponseEntity<?> initiate(
            @RequestBody String body,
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
        } catch (AttemptException.Rejected e) {
            return problem(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
        } catch (PriceUnavailableException e) {
            log.warn("Attempt {} not started: {}", request.attemptId(), e.getMessage());
            return problem(HttpStatus.BAD_GATEWAY, "Exchange rate is not available");
        }
    }

    @GetMapping("/{attemptId}")
    public ResponseEntity<?> status(
            @PathVariable UUID attemptId, HttpServletRequest http,
            @RequestHeader(value = HmacSigner.TIMESTAMP_HEADER, required = false) String timestamp,
            @RequestHeader(value = HmacSigner.SIGNATURE_HEADER, required = false) String signature) {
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
