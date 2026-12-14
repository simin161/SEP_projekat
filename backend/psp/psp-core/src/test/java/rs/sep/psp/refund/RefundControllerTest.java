package rs.sep.psp.refund;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import rs.sep.psp.config.SecurityConfig;
import rs.sep.psp.model.Merchant;
import rs.sep.psp.security.MerchantSignature;
import rs.sep.psp.security.SessionService;
import rs.sep.psp.service.PaymentService;
import rs.sep.psp.util.ClientIpResolver;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Prava SecurityConfig i pravi MerchantSignature (fiksiran sat); servisi su mock-ovi. */
@WebMvcTest(RefundController.class)
@Import({SecurityConfig.class, ClientIpResolver.class, RefundControllerTest.TestBeans.class})
class RefundControllerTest {

    private static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");
    private static final String TS = String.valueOf(NOW.getEpochSecond());
    private static final String SECRET = "merchant-api-secret";
    private static final String BODY = "{\"paymentId\":\"9a7b6c5d-4e3f-4a1b-8c2d-0e1f2a3b4c5d\",\"merchantOrderId\":\"ORDER-7\"}";
    private static final MerchantSignature SIGNER = new MerchantSignature(Clock.fixed(NOW, ZoneOffset.UTC));

    @TestConfiguration
    static class TestBeans {
        @Bean
        MerchantSignature merchantSignature() {
            return SIGNER;
        }
    }

    @Autowired
    MockMvc mvc;

    @MockitoBean
    PaymentService paymentService;

    @MockitoBean
    RefundService refundService;

    @MockitoBean
    SessionService sessionService;

    private final Merchant merchant = Merchant.builder().merchantId("parking-local").build();

    private MockHttpServletRequestBuilder signedPost(String body) {
        given(paymentService.findActiveMerchant("parking-local")).willReturn(Optional.of(merchant));
        given(paymentService.secretOf(merchant)).willReturn(SECRET);
        return post("/api/v1/refunds").contentType(MediaType.APPLICATION_JSON).content(body)
                .header("X-Merchant-Id", "parking-local")
                .header("X-Timestamp", TS)
                .header("X-Nonce", "nonce-1")
                .header("X-Signature", SIGNER.sign(SECRET, "/api/v1/refunds", TS, "nonce-1", body));
    }

    @Test
    void signedRequestIsRefunded() throws Exception {
        given(refundService.refund(any(), any())).willReturn(new MerchantRefundResponse("r-1",
                "9a7b6c5d-4e3f-4a1b-8c2d-0e1f2a3b4c5d", "ORDER-7", "SUCCEEDED", new BigDecimal("350.00"), "RSD", NOW));

        mvc.perform(signedPost(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.merchantOrderId").value("ORDER-7"));
    }

    @Test
    void wrongSignatureIsRejected() throws Exception {
        given(paymentService.findActiveMerchant("parking-local")).willReturn(Optional.of(merchant));
        given(paymentService.secretOf(merchant)).willReturn(SECRET);

        mvc.perform(post("/api/v1/refunds").contentType(MediaType.APPLICATION_JSON).content(BODY)
                        .header("X-Merchant-Id", "parking-local").header("X-Timestamp", TS)
                        .header("X-Nonce", "nonce-1").header("X-Signature", "bm90LWEtc2lnbmF0dXJl"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(refundService);
    }

    @Test
    void unknownMerchantIsRejected() throws Exception {
        given(paymentService.findActiveMerchant(any())).willReturn(Optional.empty());

        mvc.perform(post("/api/v1/refunds").contentType(MediaType.APPLICATION_JSON).content(BODY)
                        .header("X-Merchant-Id", "nobody"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(refundService);
    }

    @Test
    void unknownPaymentIsNotFound() throws Exception {
        given(refundService.refund(any(), any())).willThrow(new RefundException.NotFound());

        mvc.perform(signedPost(BODY)).andExpect(status().isNotFound());
    }

    @Test
    void unchargedPaymentIsConflict() throws Exception {
        given(refundService.refund(any(), any())).willThrow(new RefundException.NotRefundable());

        mvc.perform(signedPost(BODY)).andExpect(status().isConflict());
    }

    @Test
    void unreachablePluginIsBadGateway() throws Exception {
        given(refundService.refund(any(), any())).willThrow(new RefundException.Unavailable(null));

        mvc.perform(signedPost(BODY)).andExpect(status().isBadGateway());
    }

    @Test
    void missingOrderIdIsBadRequest() throws Exception {
        mvc.perform(signedPost("{\"paymentId\":\"9a7b6c5d-4e3f-4a1b-8c2d-0e1f2a3b4c5d\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(refundService);
    }
}
