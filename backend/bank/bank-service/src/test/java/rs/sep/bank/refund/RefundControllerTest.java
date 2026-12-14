package rs.sep.bank.refund;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import rs.sep.bank.form.PspSignatureVerifier;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(RefundController.class)
@Import(RefundControllerTest.TestBeans.class)
class RefundControllerTest {

    private static final String SECRET = "test-only-bank-psp-secret";
    private static final String BODY =
            "{\"merchantId\":\"PARKING-001\",\"stan\":41,\"pspTimestamp\":\"2026-12-14T09:50:00Z\"}";

    /** Prava SecurityConfig banke i pravi verifikator potpisa, sa test kljucem. */
    @TestConfiguration
    @ComponentScan(basePackages = "rs.sep.bank.config", useDefaultFilters = false,
            includeFilters = @ComponentScan.Filter(type = FilterType.REGEX, pattern = ".*\\.SecurityConfig"))
    static class TestBeans {
        @Bean
        PspSignatureVerifier pspSignatureVerifier() {
            return new PspSignatureVerifier(SECRET, Clock.systemUTC());
        }
    }

    @Autowired
    MockMvc mvc;

    @MockitoBean
    RefundService refundService;

    // SecurityConfig ukljucuje JWT resource server za /api/mobile/**, kome treba dekoder.
    @MockitoBean
    JwtDecoder jwtDecoder;

    private ResultActions send(String body, String signature) throws Exception {
        String timestamp = String.valueOf(Instant.now().getEpochSecond());
        return mvc.perform(post(RefundController.PATH).contentType(MediaType.APPLICATION_JSON)
                .header("X-Timestamp", timestamp)
                .header("X-Signature", signature != null ? signature : sign(timestamp, body))
                .content(body));
    }

    private static String sign(String timestamp, String body) throws Exception {
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(body.getBytes(StandardCharsets.UTF_8)));
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String canonical = "POST\n" + RefundController.PATH + "\n" + timestamp + "\n" + hash;
        return Base64.getEncoder().encodeToString(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void signedRequestRefundsThePayment() throws Exception {
        given(refundService.refund(any())).willReturn(new RefundResponse("100052", "SUCCEEDED",
                new BigDecimal("100.00"), "RSD", "gtid-refund", "gtid-payment", Instant.now()));

        send(BODY, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.paymentId").value("100052"))
                .andExpect(jsonPath("$.amount").value(100.00));
    }

    @Test
    void wrongSignatureIsRejectedBeforeAnythingIsRefunded() throws Exception {
        send(BODY, "bm90LWEtc2lnbmF0dXJl").andExpect(status().isUnauthorized());

        verify(refundService, never()).refund(any());
    }

    @Test
    void unchargedPaymentIsConflict() throws Exception {
        given(refundService.refund(any())).willThrow(new RefundException.NotRefundable("Payment has no successful charge"));

        send(BODY, null).andExpect(status().isConflict());
    }

    @Test
    void unknownPaymentIsNotFound() throws Exception {
        given(refundService.refund(any())).willThrow(new RefundException.NotFound("Payment not found"));

        send(BODY, null).andExpect(status().isNotFound());
    }

    @Test
    void missingFieldIsBadRequest() throws Exception {
        send("{\"merchantId\":\"PARKING-001\"}", null).andExpect(status().isBadRequest());

        verify(refundService, never()).refund(any());
    }
}
