package rs.sep.plugin.crypto.controller;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
import rs.sep.plugin.crypto.dto.AttemptStatusResponse;
import rs.sep.plugin.crypto.dto.InitiateAttemptResponse;
import rs.sep.plugin.crypto.price.PriceUnavailableException;
import rs.sep.plugin.crypto.security.HmacSigner;
import rs.sep.plugin.crypto.security.PspRequestVerifier;
import rs.sep.plugin.crypto.service.AttemptException;
import rs.sep.plugin.crypto.service.AttemptService;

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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AttemptController.class)
@Import(AttemptControllerTest.TestBeans.class)
class AttemptControllerTest {

    private static final String SECRET = "dev-psp-plugin-secret-change-me";
    private static final HmacSigner SIGNER = new HmacSigner(SECRET);
    private static final Instant NOW = Instant.parse("2027-01-01T12:00:00Z");
    private static final String TS = String.valueOf(NOW.getEpochSecond());
    private static final String PATH = "/api/v1/attempts";
    private static final UUID ATTEMPT = UUID.fromString("5f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c");
    private static final String BODY = """
            {"attemptId":"5f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c","method":"CRYPTO","amount":100.00,"currency":"RSD",\
            "bankMerchantId":"xpub-of-merchant","returnUrl":null,"expiresAt":"2027-01-01T12:15:00Z"}""";
    private static final InitiateAttemptResponse RESPONSE = new InitiateAttemptResponse(ATTEMPT, "SHOW_ADDRESS",
            "ethereum:0xabc@11155111?value=670000000000000", Instant.parse("2027-01-01T12:13:00Z"), "0xabc",
            "0.000670", "ETH");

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
    AttemptService attemptService;

    private static MockHttpServletRequestBuilder signedPost(String body) {
        return post(PATH).contentType(MediaType.APPLICATION_JSON).content(body)
                .header(HmacSigner.TIMESTAMP_HEADER, TS)
                .header(HmacSigner.SIGNATURE_HEADER, SIGNER.sign("POST", PATH, TS, body));
    }

    private static MockHttpServletRequestBuilder signedGet(String path) {
        return get(path).header(HmacSigner.TIMESTAMP_HEADER, TS)
                .header(HmacSigner.SIGNATURE_HEADER, SIGNER.sign("GET", path, TS, ""));
    }

    @Test
    void newAttemptReturns201WithAddressAndAmount() throws Exception {
        given(attemptService.initiate(any())).willReturn(new AttemptService.Outcome(RESPONSE, true));

        mvc.perform(signedPost(BODY))
                .andExpect(status().isCreated())
                .andExpect(content().json("""
                        {"attemptId":"5f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c","action":"SHOW_ADDRESS",
                         "qrText":"ethereum:0xabc@11155111?value=670000000000000",
                         "expiresAt":"2027-01-01T12:13:00Z","payTo":"0xabc","payAmount":"0.000670","payAsset":"ETH"}
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void repeatedAttemptReturns200() throws Exception {
        given(attemptService.initiate(any())).willReturn(new AttemptService.Outcome(RESPONSE, false));

        mvc.perform(signedPost(BODY)).andExpect(status().isOk());
    }

    @Test
    void unsignedOrChangedRequestReturns401() throws Exception {
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Invalid signature"));
        mvc.perform(signedPost(BODY).content(BODY.replace("100.00", "1.00")))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(attemptService);
    }

    @Test
    void brokenJsonReturns400() throws Exception {
        mvc.perform(signedPost("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Invalid request body"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '\'', value = {
            "\"RSD\"                  | \"GBP\"",
            "\"CRYPTO\"               | \"CARD\"",
            "100.00                   | 0",
            "100.00                   | 100.001",
            "\"xpub-of-merchant\"     | \" \"",
            "\"2027-01-01T12:15:00Z\" | null"
    })
    void invalidFieldReturns400(String valid, String invalid) throws Exception {
        mvc.perform(signedPost(BODY.replace(valid, invalid)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Invalid request fields"));
        verifyNoInteractions(attemptService);
    }

    @Test
    void differentDataReturns409() throws Exception {
        willThrow(new AttemptException.Conflict()).given(attemptService).initiate(any());

        mvc.perform(signedPost(BODY)).andExpect(status().isConflict());
    }

    @Test
    void rejectedAttemptReturns422() throws Exception {
        willThrow(new AttemptException.Rejected("Too little time left to pay")).given(attemptService).initiate(any());

        mvc.perform(signedPost(BODY))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Too little time left to pay"));
    }

    @Test
    void missingPriceReturns502WithoutDetails() throws Exception {
        willThrow(new PriceUnavailableException("internal reason")).given(attemptService).initiate(any());

        mvc.perform(signedPost(BODY))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.detail").value("Exchange rate is not available"));
    }

    @Test
    void statusReturnsAttempt() throws Exception {
        given(attemptService.find(ATTEMPT)).willReturn(Optional.of(new AttemptStatusResponse(ATTEMPT, "CRYPTO",
                "PENDING", new BigDecimal("100.00"), "RSD", null)));

        mvc.perform(signedGet(PATH + "/" + ATTEMPT))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"attemptId":"5f1c2b9e-8a4d-4c1e-9b7a-2d3e4f5a6b7c","method":"CRYPTO","status":"PENDING",
                         "amount":100.00,"currency":"RSD","globalTransactionId":null}
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void statusRequiresSignature() throws Exception {
        mvc.perform(get(PATH + "/" + ATTEMPT)).andExpect(status().isUnauthorized());
        verifyNoInteractions(attemptService);
    }

    @Test
    void unknownAttemptReturns404() throws Exception {
        given(attemptService.find(ATTEMPT)).willReturn(Optional.empty());

        mvc.perform(signedGet(PATH + "/" + ATTEMPT)).andExpect(status().isNotFound());
    }
}
