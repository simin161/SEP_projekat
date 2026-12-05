package rs.sep.parking.controller;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import rs.sep.parking.common.components.HmacSigner;
import rs.sep.parking.common.components.WebhookAuthenticator;
import rs.sep.parking.config.PspClientProperties;
import rs.sep.parking.config.SecurityConfig;
import rs.sep.parking.dto.psp.PspEvent;
import rs.sep.parking.model.enums.PspEventType;
import rs.sep.parking.service.WebhookService;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static rs.sep.parking.support.PspWebhookSigner.TEST_WEBHOOK_SECRET;
import static rs.sep.parking.support.PspWebhookSigner.event;
import static rs.sep.parking.support.PspWebhookSigner.signed;

@WebMvcTest(WebhookController.class)
@Import({SecurityConfig.class, WebhookAuthenticator.class, HmacSigner.class, WebhookControllerTest.TestBeans.class})
class WebhookControllerTest {

    private static final Instant NOW = Instant.parse("2026-11-24T19:35:00Z");

    @Autowired
    MockMvc mvc;

    @MockitoBean
    WebhookService webhookService;

    // SecurityConfig turns on the JWT resource server, which needs a decoder bean. The webhook itself uses no JWT.
    @MockitoBean
    JwtDecoder jwtDecoder;

    @Test
    void signedEventWithoutJwtIsAcceptedAndHandled() throws Exception {
        mvc.perform(signed(event("evt-1", "payment.succeeded", "o-1", "100.00"), "evt-1", NOW))
                .andExpect(status().isOk());

        ArgumentCaptor<PspEvent> captor = ArgumentCaptor.forClass(PspEvent.class);
        verify(webhookService).handle(captor.capture());
        PspEvent handled = captor.getValue();
        assertThat(handled.eventId()).isEqualTo("evt-1");
        assertThat(handled.type()).isEqualTo(PspEventType.PAYMENT_SUCCEEDED);
        assertThat(handled.paymentId()).isEqualTo("p-1");
        assertThat(handled.merchantOrderId()).isEqualTo("o-1");
        assertThat(handled.amount()).isEqualByComparingTo(new BigDecimal("100.00"));
        assertThat(handled.currency()).isEqualTo("RSD");
        assertThat(handled.globalTransactionId()).isEqualTo("gtx-1");
        assertThat(handled.occurredAt()).isEqualTo(Instant.parse("2026-11-24T19:35:00Z"));
    }

    @Test
    void failedAndExpiredEventsAreHandledToo() throws Exception {
        mvc.perform(signed(event("evt-2", "payment.failed", "o-1", "100.00"), "evt-2", NOW)).andExpect(status().isOk());
        mvc.perform(signed(event("evt-3", "payment.expired", "o-1", "100.00"), "evt-3", NOW)).andExpect(status().isOk());

        ArgumentCaptor<PspEvent> captor = ArgumentCaptor.forClass(PspEvent.class);
        verify(webhookService, org.mockito.Mockito.times(2)).handle(captor.capture());
        assertThat(captor.getAllValues()).extracting(PspEvent::type)
                .containsExactly(PspEventType.PAYMENT_FAILED, PspEventType.PAYMENT_EXPIRED);
    }

    @Test
    void unsignedRequestIs401() throws Exception {
        mvc.perform(post("/api/psp/webhooks").contentType(MediaType.APPLICATION_JSON)
                        .content(event("evt-1", "payment.succeeded", "o-1", "100.00")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Invalid webhook signature."));

        verify(webhookService, never()).handle(any());
    }

    @Test
    void tamperedBodyIs401() throws Exception {
        String signedBody = event("evt-1", "payment.succeeded", "o-1", "100.00");
        String tampered = event("evt-1", "payment.succeeded", "o-1", "1.00");

        mvc.perform(signed(signedBody, "evt-1", NOW).content(tampered))
                .andExpect(status().isUnauthorized());

        verify(webhookService, never()).handle(any());
    }

    @Test
    void staleTimestampIs401() throws Exception {
        mvc.perform(signed(event("evt-1", "payment.succeeded", "o-1", "100.00"), "evt-1", NOW.minusSeconds(301)))
                .andExpect(status().isUnauthorized());

        verify(webhookService, never()).handle(any());
    }

    @Test
    void everyAuthenticationFailureGetsTheSameAnswer() throws Exception {
        String unsigned = mvc.perform(post("/api/psp/webhooks").contentType(MediaType.APPLICATION_JSON)
                        .content(event("evt-1", "payment.succeeded", "o-1", "100.00")))
                .andReturn().getResponse().getContentAsString();
        String stale = mvc.perform(signed(event("evt-1", "payment.succeeded", "o-1", "100.00"), "evt-1", NOW.minusSeconds(600)))
                .andReturn().getResponse().getContentAsString();

        assertThat(stale).isEqualTo(unsigned);
    }

    @Test
    void malformedJsonIs400() throws Exception {
        mvc.perform(signed("{not json", "evt-1", NOW))
                .andExpect(status().isBadRequest());

        verify(webhookService, never()).handle(any());
    }

    @Test
    void missingRequiredFieldIs400() throws Exception {
        String withoutOrder = """
                {"eventId":"evt-1","type":"payment.succeeded","paymentId":"p-1"}""";

        mvc.perform(signed(withoutOrder, "evt-1", NOW))
                .andExpect(status().isBadRequest());

        verify(webhookService, never()).handle(any());
    }

    @Test
    void unknownEventTypeIs400() throws Exception {
        mvc.perform(signed(event("evt-1", "payment.teleported", "o-1", "100.00"), "evt-1", NOW))
                .andExpect(status().isBadRequest());

        verify(webhookService, never()).handle(any());
    }

    @Test
    void knownButIgnoredEventTypeIsAcknowledged() throws Exception {
        // Rejecting it would make the PSP retry forever.
        mvc.perform(signed(event("evt-9", "refund.succeeded", "o-1", "100.00"), "evt-9", NOW))
                .andExpect(status().isOk());

        verify(webhookService, never()).handle(any());
    }

    @Test
    void processingFailureIsNotSwallowedSoThePspRetries() {
        willThrow(new IllegalStateException("No payment handler for INITIAL orders")).given(webhookService).handle(any());

        assertThatThrownBy(() -> mvc.perform(signed(event("evt-1", "payment.succeeded", "o-1", "100.00"), "evt-1", NOW)))
                .hasRootCauseInstanceOf(IllegalStateException.class)
                .hasRootCauseMessage("No payment handler for INITIAL orders");
    }

    @TestConfiguration
    static class TestBeans {

        @Bean
        PspClientProperties pspClientProperties() {
            return new PspClientProperties("http://psp.test", "parking-test", "api-secret", TEST_WEBHOOK_SECRET);
        }

        @Bean
        Clock clock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }
}
