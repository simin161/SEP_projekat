package rs.sep.bank.card;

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
import rs.sep.bank.dto.PaymentResultDTO;
import rs.sep.bank.exception.PaymentException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(CardPageController.class)
@Import(CardPageControllerTest.TestBeans.class)
class CardPageControllerTest {

    private static final String PAYMENT_ID = "100042";
    private static final String SECRET = "test-only-link-secret-0123456789abcdef";

    /** Prava SecurityConfig banke (package-private, pa se ukljucuje skeniranjem) i pravi potpisivac linka. */
    @TestConfiguration
    @ComponentScan(basePackages = "rs.sep.bank.config", useDefaultFilters = false,
            includeFilters = @ComponentScan.Filter(type = FilterType.REGEX, pattern = ".*\\.SecurityConfig"))
    static class TestBeans {
        @Bean
        PaymentLinkSigner paymentLinkSigner() {
            return new PaymentLinkSigner(new CardProperties("http://localhost:8086", SECRET,
                    new CardProperties.Keys(null, null, null), false));
        }
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    PaymentLinkSigner signer;

    @MockitoBean
    CardFormViewService viewService;

    @MockitoBean
    CardPaymentService cardPaymentService;

    // SecurityConfig ukljucuje JWT resource server za /api/mobile/**, kome treba dekoder.
    @MockitoBean
    JwtDecoder jwtDecoder;

    private static CardFormView view(CardFormView.State state) {
        return new CardFormView(PAYMENT_ID, "PARKING SERVIS DOO", new BigDecimal("1350.50"), "RSD",
                Instant.now().plusSeconds(600), state, "https://localhost:5173/checkout/abc");
    }

    private String token() {
        return signer.token(PAYMENT_ID);
    }

    @Test
    void showsFormWithAmountFromDatabaseWithoutLogin() throws Exception {
        given(viewService.find(PAYMENT_ID)).willReturn(Optional.of(view(CardFormView.State.PAYABLE)));

        mvc.perform(get("/pay/card/{id}", PAYMENT_ID).param("t", token()))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(containsString("PARKING SERVIS DOO")))
                .andExpect(content().string(containsString("1.350,50")))
                .andExpect(content().string(containsString("name=\"pan\"")))
                .andExpect(content().string(containsString("name=\"securityCode\"")))
                .andExpect(content().string(containsString("VISA")))
                .andExpect(content().string(not(containsString("name=\"amount\""))));
    }

    @Test
    void formShowsLogosOfAcceptedCards() throws Exception {
        given(viewService.find(PAYMENT_ID)).willReturn(Optional.of(view(CardFormView.State.PAYABLE)));

        mvc.perform(get("/pay/card/{id}", PAYMENT_ID).param("t", token()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("We accept")))
                .andExpect(content().string(containsString("data-brand=\"visa\"")))
                .andExpect(content().string(containsString("data-brand=\"mastercard\"")))
                .andExpect(content().string(containsString("data-brand=\"dinacard\"")));
    }

    @Test
    void rejectsLinkWithoutValidToken() throws Exception {
        mvc.perform(get("/pay/card/{id}", PAYMENT_ID).param("t", "forged"))
                .andExpect(status().isNotFound())
                .andExpect(content().string(containsString("Payment not found")));
        mvc.perform(get("/pay/card/{id}", PAYMENT_ID))
                .andExpect(status().isNotFound());

        verifyNoInteractions(viewService, cardPaymentService);
    }

    @Test
    void unknownOrNonCardFormIsNotFound() throws Exception {
        given(viewService.find(PAYMENT_ID)).willReturn(Optional.empty());

        mvc.perform(get("/pay/card/{id}", PAYMENT_ID).param("t", token()))
                .andExpect(status().isNotFound());
    }

    @Test
    void usedFormShowsNoticeInsteadOfForm() throws Exception {
        given(viewService.find(PAYMENT_ID)).willReturn(Optional.of(view(CardFormView.State.USED)));

        mvc.perform(get("/pay/card/{id}", PAYMENT_ID).param("t", token()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("already been used")))
                .andExpect(content().string(not(containsString("name=\"pan\""))));
    }

    @Test
    void badFieldFormatRedisplaysFormAndDoesNotPay() throws Exception {
        given(viewService.find(PAYMENT_ID)).willReturn(Optional.of(view(CardFormView.State.PAYABLE)));

        mvc.perform(post("/pay/card/{id}", PAYMENT_ID).param("t", token())
                        .param("holderName", "MARKO MARKOVIC")
                        .param("pan", "4111 1111")
                        .param("expiry", "1229")
                        .param("securityCode", "123"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(content().string(containsString("12 to 19 digits")))
                .andExpect(content().string(containsString("MM/YY")))
                .andExpect(content().string(not(containsString("value=\"123\""))));

        verify(cardPaymentService, never()).pay(any(), any());
    }

    @Test
    void validFieldsGoToPaymentServiceAndShowResult() throws Exception {
        given(viewService.find(PAYMENT_ID)).willReturn(Optional.of(view(CardFormView.State.PAYABLE)));
        given(cardPaymentService.pay(eq(PAYMENT_ID), any())).willReturn(new PaymentResultDTO(PAYMENT_ID,
                UUID.randomUUID(), "SUCCEEDED", new BigDecimal("1350.50"), "RSD", "Payment successful"));

        mvc.perform(post("/pay/card/{id}", PAYMENT_ID).param("t", token())
                        .param("holderName", "MARKO MARKOVIC")
                        .param("pan", "4111 1111 1111 1111")
                        .param("expiry", "12/29")
                        .param("securityCode", "123"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Payment successful")))
                .andExpect(content().string(containsString("href=\"https://localhost:5173/checkout/abc\"")));

        verify(cardPaymentService).pay(eq(PAYMENT_ID), any());
    }

    @Test
    void paymentExceptionShowsFailedResult() throws Exception {
        given(viewService.find(PAYMENT_ID)).willReturn(Optional.of(view(CardFormView.State.PAYABLE)));
        given(cardPaymentService.pay(eq(PAYMENT_ID), any())).willThrow(new PaymentException("Payment has expired"));

        mvc.perform(post("/pay/card/{id}", PAYMENT_ID).param("t", token())
                        .param("holderName", "MARKO MARKOVIC")
                        .param("pan", "4111 1111 1111 1111")
                        .param("expiry", "12/29")
                        .param("securityCode", "123"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Payment failed")))
                .andExpect(content().string(containsString("Payment has expired")));
    }

    @Test
    void requestToStringNeverShowsPanOrCvv() {
        CardPaymentRequest request = new CardPaymentRequest();
        request.setPan("4111 1111 1111 1111");
        request.setSecurityCode("123");
        request.setExpiry("12/29");

        String text = request.toString();

        org.assertj.core.api.Assertions.assertThat(text)
                .contains("****1111")
                .doesNotContain("4111111111111111", "4111 1111", "123");
    }
}
