package rs.sep.psp.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import rs.sep.psp.config.SecurityConfig;
import rs.sep.psp.dto.response.PaymentStatusResponseDTO;
import rs.sep.psp.model.Merchant;
import rs.sep.psp.security.MerchantSignature;
import rs.sep.psp.security.SessionService;
import rs.sep.psp.service.PaymentService;
import rs.sep.psp.util.ClientIpResolver;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Real SecurityConfig and MerchantSignature (fixed clock); the signature is computed here, as a merchant would. */
@WebMvcTest(PaymentController.class)
@Import({SecurityConfig.class, ClientIpResolver.class, PaymentStatusControllerTest.TestBeans.class})
class PaymentStatusControllerTest {

    private static final Instant NOW = Instant.parse("2026-12-16T10:00:00Z");
    private static final String TS = String.valueOf(NOW.getEpochSecond());
    private static final String SECRET = "merchant-api-secret";
    private static final String TARGET = "/api/v1/payments?merchantOrderId=ORDER-7";

    @TestConfiguration
    static class TestBeans {
        @Bean
        MerchantSignature merchantSignature() {
            return new MerchantSignature(Clock.fixed(NOW, ZoneOffset.UTC));
        }
    }

    @Autowired
    MockMvc mvc;

    @MockitoBean
    PaymentService paymentService;

    @MockitoBean
    SessionService sessionService;

    private final Merchant merchant = Merchant.builder().merchantId("parking-local").build();

    @BeforeEach
    void setUp() {
        given(paymentService.findActiveMerchant("parking-local")).willReturn(Optional.of(merchant));
        given(paymentService.secretOf(merchant)).willReturn(SECRET);
        given(paymentService.findStatus(merchant, "ORDER-7")).willReturn(Optional.of(new PaymentStatusResponseDTO(
                "p-1", "ORDER-7", "SUCCEEDED", "100.00", "RSD", "GTX-1", Instant.parse("2026-12-16T10:15:00Z"))));
    }

    @Test
    void merchantReadsStatusOfItsPayment() throws Exception {
        mvc.perform(signedGet(TARGET, sign("GET", TARGET)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentId").value("p-1"))
                .andExpect(jsonPath("$.merchantOrderId").value("ORDER-7"))
                .andExpect(jsonPath("$.status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.amount").value("100.00"))
                .andExpect(jsonPath("$.currency").value("RSD"))
                .andExpect(jsonPath("$.globalTransactionId").value("GTX-1"))
                .andExpect(jsonPath("$.expiresAt").value("2026-12-16T10:15:00Z"));
    }

    @Test
    void unknownOrderIsNotFound() throws Exception {
        String target = "/api/v1/payments?merchantOrderId=ORDER-8";
        given(paymentService.findStatus(merchant, "ORDER-8")).willReturn(Optional.empty());

        mvc.perform(signedGet(target, sign("GET", target))).andExpect(status().isNotFound());
    }

    @Test
    void signatureForAnotherOrderIsRejected() throws Exception {
        String signature = sign("GET", "/api/v1/payments?merchantOrderId=ORDER-8");

        mvc.perform(signedGet(TARGET, signature)).andExpect(status().isUnauthorized());
        verify(paymentService, never()).findStatus(any(), any());
    }

    @Test
    void signatureForAnotherMethodIsRejected() throws Exception {
        mvc.perform(signedGet(TARGET, sign("POST", TARGET))).andExpect(status().isUnauthorized());
        verify(paymentService, never()).findStatus(any(), any());
    }

    @Test
    void unknownMerchantIsRejected() throws Exception {
        given(paymentService.findActiveMerchant(any())).willReturn(Optional.empty());

        mvc.perform(signedGet(TARGET, sign("GET", TARGET))).andExpect(status().isUnauthorized());
        verify(paymentService, never()).findStatus(any(), any());
    }

    @Test
    void missingOrderIdIsBadRequest() throws Exception {
        String target = "/api/v1/payments";

        mvc.perform(signedGet(target, sign("GET", target))).andExpect(status().isBadRequest());
    }

    private static MockHttpServletRequestBuilder signedGet(String target, String signature) {
        return get(URI.create(target))
                .header("X-Merchant-Id", "parking-local")
                .header("X-Timestamp", TS)
                .header("X-Nonce", "nonce-1")
                .header("X-Signature", signature);
    }

    private static String sign(String method, String target) throws Exception {
        String bodyHash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(new byte[0]));
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String canonical = method + "\n" + target + "\n" + TS + "\nnonce-1\n" + bodyHash;
        return Base64.getEncoder().encodeToString(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));
    }
}
