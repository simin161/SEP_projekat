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
import rs.sep.plugin.card.dto.RefundResponse;
import rs.sep.plugin.card.security.HmacSigner;
import rs.sep.plugin.card.security.PspProperties;
import rs.sep.plugin.card.security.PspRequestVerifier;
import rs.sep.plugin.card.service.RefundException;
import rs.sep.plugin.card.service.RefundService;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Pravi SecurityConfig i pravi PspRequestVerifier (fiksiran sat), servis je mock. */
@WebMvcTest(RefundController.class)
@Import(RefundControllerTest.TestBeans.class)
class RefundControllerTest {

    private static final String SECRET = "dev-psp-plugin-secret-change-me";
    private static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");
    private static final String TS = String.valueOf(NOW.getEpochSecond());
    private static final UUID ATTEMPT = UUID.fromString("5f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c");
    private static final UUID REFUND = UUID.fromString("0b6d1c3e-2f4a-4b5c-8d9e-1a2b3c4d5e6f");
    private static final String BODY = "{\"refundId\":\"" + REFUND + "\",\"attemptId\":\"" + ATTEMPT + "\"}";
    private static final HmacSigner SIGNER = new HmacSigner(SECRET);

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
    RefundService refundService;

    private static MockHttpServletRequestBuilder signedPost(String body) {
        return post("/api/v1/refunds").contentType(MediaType.APPLICATION_JSON).content(body)
                .header(HmacSigner.TIMESTAMP_HEADER, TS)
                .header(HmacSigner.SIGNATURE_HEADER, SIGNER.signPost("/api/v1/refunds", TS, body));
    }

    @Test
    void signedRequestIsRefunded() throws Exception {
        given(refundService.refund(any())).willReturn(new RefundResponse(REFUND, ATTEMPT, "SUCCEEDED",
                new BigDecimal("350.00"), "RSD", "gtid-refund", NOW));

        mvc.perform(signedPost(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.attemptId").value(ATTEMPT.toString()))
                .andExpect(jsonPath("$.globalTransactionId").value("gtid-refund"));
    }

    @Test
    void unsignedRequestIsRejected() throws Exception {
        mvc.perform(post("/api/v1/refunds").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(refundService);
    }

    @Test
    void unknownAttemptIsNotFound() throws Exception {
        given(refundService.refund(any())).willThrow(new RefundException.NotFound());

        mvc.perform(signedPost(BODY)).andExpect(status().isNotFound());
    }

    @Test
    void unchargedAttemptIsConflict() throws Exception {
        given(refundService.refund(any())).willThrow(new RefundException.NotRefundable());

        mvc.perform(signedPost(BODY)).andExpect(status().isConflict());
    }

    @Test
    void unreachableBankIsBadGateway() throws Exception {
        given(refundService.refund(any())).willThrow(new RefundException.BankUnavailable(new RuntimeException()));

        mvc.perform(signedPost(BODY)).andExpect(status().isBadGateway());
    }

    @Test
    void missingAttemptIdIsBadRequest() throws Exception {
        mvc.perform(signedPost("{\"refundId\":\"" + REFUND + "\"}")).andExpect(status().isBadRequest());
        verifyNoInteractions(refundService);
    }
}
