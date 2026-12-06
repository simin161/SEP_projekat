package rs.sep.plugin.card.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import rs.sep.plugin.card.dto.AttemptStatusResponse;
import rs.sep.plugin.card.dto.InitiateAttemptResponse;
import rs.sep.plugin.card.model.PaymentMethod;
import rs.sep.plugin.card.security.HmacSigner;
import rs.sep.plugin.card.security.PspProperties;
import rs.sep.plugin.card.security.PspRequestVerifier;
import rs.sep.plugin.card.service.AttemptException;
import rs.sep.plugin.card.service.AttemptService;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Pravi SecurityConfig i pravi PspRequestVerifier (fiksiran sat), servis je mock. */
@WebMvcTest(AttemptController.class)
@Import(AttemptControllerTest.TestBeans.class)
class AttemptControllerTest {

    private static final String SECRET = "dev-psp-plugin-secret-change-me";
    private static final Instant NOW = Instant.parse("2026-12-05T12:00:00Z");
    private static final String TS = String.valueOf(NOW.getEpochSecond());
    private static final UUID ATTEMPT = UUID.fromString("5f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c");
    private static final String QR_BODY = "{\"attemptId\":\"" + ATTEMPT + "\",\"method\":\"IPS_QR\",\"amount\":350.00,"
            + "\"currency\":\"RSD\",\"bankMerchantId\":\"PARKING-001\"}";

    @TestConfiguration
    @ComponentScan(basePackages = "rs.sep.plugin.card.config", useDefaultFilters = false,
            includeFilters = @ComponentScan.Filter(type = FilterType.REGEX, pattern = ".*\\.SecurityConfig"))
    static class TestBeans {
        @Bean
        PspRequestVerifier pspRequestVerifier() {
            return new PspRequestVerifier(new PspProperties(SECRET), Clock.fixed(NOW, ZoneOffset.UTC));
        }
    }

    @Autowired
    MockMvc mvc;

    @MockitoBean
    AttemptService attemptService;

    private static final HmacSigner SIGNER = new HmacSigner(SECRET);

    private static MockHttpServletRequestBuilder signedPost(String body) {
        return post("/api/v1/attempts").contentType(MediaType.APPLICATION_JSON).content(body)
                .header(HmacSigner.TIMESTAMP_HEADER, TS)
                .header(HmacSigner.SIGNATURE_HEADER, SIGNER.signPost("/api/v1/attempts", TS, body));
    }

    private static InitiateAttemptResponse qrResponse() {
        return new InitiateAttemptResponse(ATTEMPT, InitiateAttemptResponse.Action.SHOW_QR, null, "K:PR|V:01",
                "iVBOR", Instant.parse("2026-12-05T12:15:00Z"));
    }

    @Test
    void unsignedRequestIsRejected() throws Exception {
        mvc.perform(post("/api/v1/attempts").contentType(MediaType.APPLICATION_JSON).content(QR_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Invalid signature"));
        verifyNoInteractions(attemptService);
    }

    @Test
    void bodyChangedAfterSigningIsRejected() throws Exception {
        String signature = SIGNER.signPost("/api/v1/attempts", TS, QR_BODY);
        mvc.perform(post("/api/v1/attempts").contentType(MediaType.APPLICATION_JSON)
                        .content(QR_BODY.replace("350.00", "1.00"))
                        .header(HmacSigner.TIMESTAMP_HEADER, TS).header(HmacSigner.SIGNATURE_HEADER, signature))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(attemptService);
    }

    @Test
    void newAttemptReturns201WithQr() throws Exception {
        given(attemptService.initiate(any())).willReturn(new AttemptService.Outcome(qrResponse(), true));

        mvc.perform(signedPost(QR_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.attemptId").value(ATTEMPT.toString()))
                .andExpect(jsonPath("$.action").value("SHOW_QR"))
                .andExpect(jsonPath("$.qrText").value("K:PR|V:01"))
                .andExpect(jsonPath("$.qrImage").value("iVBOR"))
                .andExpect(jsonPath("$.expiresAt").value("2026-12-05T12:15:00Z"));
    }

    @Test
    void repeatedAttemptReturns200() throws Exception {
        given(attemptService.initiate(any())).willReturn(new AttemptService.Outcome(qrResponse(), false));

        mvc.perform(signedPost(QR_BODY)).andExpect(status().isOk());
    }

    @Test
    void invalidFieldsReturn400() throws Exception {
        mvc.perform(signedPost(QR_BODY.replace("\"RSD\"", "\"rsd\"")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Invalid request fields"));
        mvc.perform(signedPost(QR_BODY.replace("350.00", "350.001")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(attemptService);
    }

    @Test
    void cardWithoutReturnUrlReturns400() throws Exception {
        mvc.perform(signedPost(QR_BODY.replace("IPS_QR", "CARD")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Invalid request fields"));
    }

    @Test
    void brokenJsonReturns400() throws Exception {
        mvc.perform(signedPost("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Invalid request body"));
    }

    @Test
    void serviceErrorsMapToContractCodes() throws Exception {
        willThrow(new AttemptException.Conflict()).given(attemptService).initiate(any());
        mvc.perform(signedPost(QR_BODY)).andExpect(status().isConflict());

        willThrow(new AttemptException.RejectedByBank()).given(attemptService).initiate(any());
        mvc.perform(signedPost(QR_BODY)).andExpect(status().isUnprocessableContent());

        willThrow(new AttemptException.BankUnavailable(null)).given(attemptService).initiate(any());
        mvc.perform(signedPost(QR_BODY))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.detail").value("Bank unavailable"));
    }

    @Test
    void statusRequiresSignatureAndReturnsAttempt() throws Exception {
        String path = "/api/v1/attempts/" + ATTEMPT;
        given(attemptService.find(ATTEMPT)).willReturn(Optional.of(new AttemptStatusResponse(ATTEMPT,
                PaymentMethod.IPS_QR, "PENDING", new BigDecimal("350.00"), "RSD", 17,
                Instant.parse("2026-12-05T11:59:59.123Z"), null, null)));

        mvc.perform(get(path)).andExpect(status().isUnauthorized());

        mvc.perform(get(path).header(HmacSigner.TIMESTAMP_HEADER, TS)
                        .header(HmacSigner.SIGNATURE_HEADER, SIGNER.sign("GET", path, TS, "")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.stan").value(17));
    }

    @Test
    void unknownAttemptReturns404() throws Exception {
        UUID unknown = UUID.randomUUID();
        String path = "/api/v1/attempts/" + unknown;
        given(attemptService.find(unknown)).willReturn(Optional.empty());

        mvc.perform(get(path).header(HmacSigner.TIMESTAMP_HEADER, TS)
                        .header(HmacSigner.SIGNATURE_HEADER, SIGNER.sign("GET", path, TS, "")))
                .andExpect(status().isNotFound());
    }
}
