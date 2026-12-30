package rs.sep.parking.controller;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import rs.sep.parking.config.SecurityConfig;
import rs.sep.parking.dto.ExtensionOptions;
import rs.sep.parking.dto.ParkingOrderResponse;
import rs.sep.parking.dto.PriceQuote;
import rs.sep.parking.exceptions.DuplicateFoundException;
import rs.sep.parking.exceptions.NotFoundException;
import rs.sep.parking.exceptions.RuleViolationException;
import rs.sep.parking.model.enums.OrderStatus;
import rs.sep.parking.model.enums.OrderType;
import rs.sep.parking.service.ExtensionService;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ExtensionController.class)
@Import(SecurityConfig.class)
class ExtensionControllerTest {

    private static final UUID ANA = UUID.randomUUID();
    private static final UUID SESSION = UUID.randomUUID();
    private static final String URL = "/api/sessions/" + SESSION + "/extensions";

    @Autowired
    MockMvc mvc;

    @MockitoBean
    ExtensionService extensionService;

    @MockitoBean
    JwtDecoder jwtDecoder;

    @Test
    void everyEndpointNeedsAToken() throws Exception {
        mvc.perform(get(URL + "/options")).andExpect(status().isUnauthorized());
        mvc.perform(get(URL + "/quote").param("durationMinutes", "60")).andExpect(status().isUnauthorized());
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"durationMinutes\":60}"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(extensionService);
    }

    @Test
    void optionsAreReturnedForTheTokenUser() throws Exception {
        given(extensionService.options(ANA, SESSION)).willReturn(new ExtensionOptions(30, 90, null));

        mvc.perform(get(URL + "/options").with(ana()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stepMinutes").value(30))
                .andExpect(jsonPath("$.maxMinutes").value(90))
                .andExpect(jsonPath("$.pendingOrder").isEmpty());
    }

    @Test
    void quoteReturnsThePriceAndTheNewEnd() throws Exception {
        given(extensionService.quote(ANA, SESSION, 60)).willReturn(new PriceQuote(UUID.randomUUID(), 60,
                new BigDecimal("50.00"), "RSD", Instant.parse("2026-12-30T10:20:00Z"),
                Instant.parse("2026-12-30T11:20:00Z")));

        mvc.perform(get(URL + "/quote").param("durationMinutes", "60").with(ana()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value(50.00))
                .andExpect(jsonPath("$.endAt").value("2026-12-30T11:20:00Z"));
    }

    @Test
    void startReturnsTheCreatedOrder() throws Exception {
        UUID orderId = UUID.randomUUID();
        given(extensionService.start(ANA, SESSION, 60)).willReturn(new ParkingOrderResponse(orderId,
                OrderType.EXTENSION, OrderStatus.PENDING_PAYMENT, UUID.randomUUID(), "Druga zona", UUID.randomUUID(),
                "NS123AB", 60, new BigDecimal("50.00"), "RSD", Instant.parse("2026-12-30T10:15:00Z"), SESSION, null,
                Instant.parse("2026-12-30T10:00:00Z")));

        start("{\"durationMinutes\":60}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(orderId.toString()))
                .andExpect(jsonPath("$.type").value("EXTENSION"))
                .andExpect(jsonPath("$.sessionId").value(SESSION.toString()));
    }

    @Test
    void secondExtensionIsAConflict() throws Exception {
        given(extensionService.start(ANA, SESSION, 60)).willThrow(new DuplicateFoundException("already waiting"));

        start("{\"durationMinutes\":60}").andExpect(status().isConflict());
    }

    @Test
    void brokenRuleIsReportedWithItsCode() throws Exception {
        given(extensionService.start(ANA, SESSION, 60))
                .willThrow(new RuleViolationException("EXTENSION_NOT_ALLOWED", "no"));

        start("{\"durationMinutes\":60}")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("EXTENSION_NOT_ALLOWED"));
    }

    @Test
    void unknownSessionIsNotFound() throws Exception {
        given(extensionService.start(ANA, SESSION, 60)).willThrow(new NotFoundException("Session"));

        start("{\"durationMinutes\":60}").andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"durationMinutes\":0}", "{\"durationMinutes\":-30}"})
    void durationMustBePositive(String body) throws Exception {
        start(body).andExpect(status().isBadRequest());

        verifyNoInteractions(extensionService);
    }

    private ResultActions start(String body) throws Exception {
        return mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body).with(ana()));
    }

    private static RequestPostProcessor ana() {
        return jwt().jwt(token -> token.subject(ANA.toString()));
    }
}
