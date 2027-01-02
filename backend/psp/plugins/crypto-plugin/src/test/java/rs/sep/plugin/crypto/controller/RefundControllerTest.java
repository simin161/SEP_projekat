package rs.sep.plugin.crypto.controller;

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
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import rs.sep.plugin.crypto.config.PspProperties;
import rs.sep.plugin.crypto.dto.RefundRequest;
import rs.sep.plugin.crypto.dto.RefundResponse;
import rs.sep.plugin.crypto.security.HmacSigner;
import rs.sep.plugin.crypto.security.PspRequestVerifier;
import rs.sep.plugin.crypto.service.RefundException;
import rs.sep.plugin.crypto.service.RefundService;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(RefundController.class)
@Import(RefundControllerTest.TestBeans.class)
class RefundControllerTest {

    private static final String SECRET = "dev-psp-plugin-secret-change-me";
    private static final HmacSigner SIGNER = new HmacSigner(SECRET);
    private static final Instant NOW = Instant.parse("2027-01-01T12:00:00Z");
    private static final String TS = String.valueOf(NOW.getEpochSecond());
    private static final String PATH = "/api/v1/refunds";
    private static final UUID ATTEMPT = UUID.fromString("5f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c");
    private static final UUID REFUND = UUID.fromString("7f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c");
    private static final String BODY = """
            {"refundId":"7f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c","attemptId":"5f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c"}""";

    @TestConfiguration
    @ComponentScan(basePackages = "rs.sep.plugin.crypto.config", useDefaultFilters = false,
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
        return post(PATH).contentType(MediaType.APPLICATION_JSON).content(body)
                .header(HmacSigner.TIMESTAMP_HEADER, TS)
                .header(HmacSigner.SIGNATURE_HEADER, SIGNER.sign("POST", PATH, TS, body));
    }

    private static RefundResponse response(String status, Instant refundedAt) {
        return new RefundResponse(REFUND, ATTEMPT, status, new BigDecimal("200.00"), "RSD", "0xbb", refundedAt);
    }

    @Test
    void confirmedRefundReturns200Succeeded() throws Exception {
        given(refundService.refund(new RefundRequest(REFUND, ATTEMPT))).willReturn(response("SUCCEEDED", NOW));

        mvc.perform(signedPost(BODY))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"refundId":"7f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c",
                         "attemptId":"5f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c","status":"SUCCEEDED","amount":200.00,
                         "currency":"RSD","globalTransactionId":"0xbb","refundedAt":"2027-01-01T12:00:00Z"}
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void sentRefundReturns200Pending() throws Exception {
        given(refundService.refund(any())).willReturn(response("PENDING", null));

        mvc.perform(signedPost(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void unsignedOrChangedRequestReturns401() throws Exception {
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized());
        mvc.perform(signedPost(BODY).content(BODY.replace("5f1c", "6f1c")))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(refundService);
    }

    @Test
    void invalidBodyReturns400() throws Exception {
        mvc.perform(signedPost("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Invalid request body"));
        mvc.perform(signedPost("{\"refundId\":\"" + REFUND + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Invalid request fields"));
        verifyNoInteractions(refundService);
    }

    @Test
    void unknownAttemptReturns404() throws Exception {
        willThrow(new RefundException.NotFound()).given(refundService).refund(any());

        mvc.perform(signedPost(BODY)).andExpect(status().isNotFound());
    }

    @Test
    void attemptThatWasNotChargedReturns409() throws Exception {
        willThrow(new RefundException.NotRefundable("Attempt was not charged")).given(refundService).refund(any());

        mvc.perform(signedPost(BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Attempt was not charged"));
    }

    @Test
    void unavailableNetworkReturns502() throws Exception {
        willThrow(new RefundException.Unavailable("Crypto network is not available"))
                .given(refundService).refund(any());

        mvc.perform(signedPost(BODY))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.detail").value("Crypto network is not available"));
    }
}
