package rs.sep.parking.controller;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import rs.sep.parking.config.SecurityConfig;
import rs.sep.parking.dto.ParkingSessionResponse;
import rs.sep.parking.dto.ParkingSessionResponse.PaymentLine;
import rs.sep.parking.model.enums.OrderStatus;
import rs.sep.parking.model.enums.OrderType;
import rs.sep.parking.model.enums.SessionStatus;
import rs.sep.parking.service.ParkingSessionService;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ParkingSessionController.class)
@Import(SecurityConfig.class)
class ParkingSessionControllerTest {

    private static final UUID ANA = UUID.randomUUID();
    private static final UUID G1 = UUID.fromString("a0000000-0000-0000-0000-000000000004");

    @Autowired
    MockMvc mvc;

    @MockitoBean
    ParkingSessionService parkingSessionService;

    // SecurityConfig turns on the JWT resource server, which needs a decoder bean. jwt() below bypasses it.
    @MockitoBean
    JwtDecoder jwtDecoder;

    // --- authentication ---

    @Test
    void activeNeedsToken() throws Exception {
        mvc.perform(get("/api/sessions/active")).andExpect(status().isUnauthorized());

        verifyNoInteractions(parkingSessionService);
    }

    @Test
    void historyNeedsToken() throws Exception {
        mvc.perform(get("/api/sessions")).andExpect(status().isUnauthorized());

        verifyNoInteractions(parkingSessionService);
    }

    // --- active ---

    @Test
    void activeReturnsSessionsOfTheTokenUser() throws Exception {
        given(parkingSessionService.active(ANA)).willReturn(List.of(activeSession()));

        mvc.perform(get("/api/sessions/active").with(signedInAs(ANA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].zoneId").value(G1.toString()))
                .andExpect(jsonPath("$[0].zoneName").value("Prva zona – Stari grad"))
                .andExpect(jsonPath("$[0].plateNumber").value("NS123AB"))
                .andExpect(jsonPath("$[0].startAt").value("2026-11-24T19:30:00Z"))
                .andExpect(jsonPath("$[0].endAt").value("2026-11-24T20:30:00Z"))
                .andExpect(jsonPath("$[0].displayStatus").value("ACTIVE"))
                .andExpect(jsonPath("$[0].remainingSeconds").value(3000))
                .andExpect(jsonPath("$[0].extensionsCount").value(0))
                .andExpect(jsonPath("$[0].payments[0].type").value("INITIAL"))
                .andExpect(jsonPath("$[0].payments[0].amount").value(100.00))
                .andExpect(jsonPath("$[0].payments[0].currency").value("RSD"))
                .andExpect(jsonPath("$[0].payments[0].globalTransactionId").value("GTX-1"))
                .andExpect(jsonPath("$[0].payments[0].status").value("COMPLETED"))
                .andExpect(jsonPath("$[0].payments[0].paidAt").value("2026-11-24T19:30:05Z"));
    }

    @Test
    void noActiveSessionsIsEmptyList() throws Exception {
        given(parkingSessionService.active(ANA)).willReturn(List.of());

        mvc.perform(get("/api/sessions/active").with(signedInAs(ANA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    // --- history ---

    @Test
    void historyReturnsAPageOfTheTokenUser() throws Exception {
        given(parkingSessionService.history(eq(ANA), any()))
                .willReturn(new PageImpl<>(List.of(activeSession()), PageRequest.of(0, 20), 1));

        mvc.perform(get("/api/sessions").with(signedInAs(ANA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].payments[0].globalTransactionId").value("GTX-1"))
                .andExpect(jsonPath("$.page.size").value(20))
                .andExpect(jsonPath("$.page.number").value(0))
                .andExpect(jsonPath("$.page.totalElements").value(1))
                .andExpect(jsonPath("$.page.totalPages").value(1));
    }

    @Test
    void historyDefaultsToFirstPageOfTwenty() throws Exception {
        givenEmptyHistory();

        mvc.perform(get("/api/sessions").with(signedInAs(ANA))).andExpect(status().isOk());

        assertThat(requestedPage()).isEqualTo(PageRequest.of(0, 20));
    }

    @Test
    void historyPassesRequestedPage() throws Exception {
        givenEmptyHistory();

        mvc.perform(get("/api/sessions").param("page", "2").param("size", "5").with(signedInAs(ANA)))
                .andExpect(status().isOk());

        assertThat(requestedPage()).isEqualTo(PageRequest.of(2, 5));
    }

    @Test
    void historyPageSizeIsCappedAtHundred() throws Exception {
        givenEmptyHistory();

        mvc.perform(get("/api/sessions").param("size", "500").with(signedInAs(ANA))).andExpect(status().isOk());

        assertThat(requestedPage().getPageSize()).isEqualTo(100);
    }

    @Test
    void clientSortIsIgnored() throws Exception {
        givenEmptyHistory();

        mvc.perform(get("/api/sessions").param("sort", "userId,asc").with(signedInAs(ANA)))
                .andExpect(status().isOk());

        assertThat(requestedPage().getSort().isUnsorted()).isTrue();
    }

    // --- helpers ---

    private void givenEmptyHistory() {
        given(parkingSessionService.history(eq(ANA), any()))
                .willAnswer(invocation -> new PageImpl<>(List.of(), invocation.<Pageable>getArgument(1), 0));
    }

    private Pageable requestedPage() {
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(parkingSessionService).history(eq(ANA), pageable.capture());
        return pageable.getValue();
    }

    private static ParkingSessionResponse activeSession() {
        PaymentLine payment = new PaymentLine(UUID.randomUUID(), OrderType.INITIAL, new BigDecimal("100.00"), "RSD",
                "GTX-1", OrderStatus.COMPLETED, Instant.parse("2026-11-24T19:30:05Z"));
        return new ParkingSessionResponse(UUID.randomUUID(), G1, "Prva zona – Stari grad", "NS123AB",
                Instant.parse("2026-11-24T19:30:00Z"), Instant.parse("2026-11-24T20:30:00Z"),
                SessionStatus.ACTIVE, 3000, 0, List.of(payment));
    }

    private static RequestPostProcessor signedInAs(UUID userId) {
        return jwt().jwt(token -> token.subject(userId.toString()));
    }
}
