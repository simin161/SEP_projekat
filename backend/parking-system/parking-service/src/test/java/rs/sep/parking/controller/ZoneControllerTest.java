package rs.sep.parking.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import rs.sep.parking.config.SecurityConfig;
import rs.sep.parking.dto.SearchCriterion;
import rs.sep.parking.dto.ZoneResponse;
import rs.sep.parking.dto.ZoneResponse.RuleResponse;
import rs.sep.parking.dto.ZoneResponse.TariffResponse;
import rs.sep.parking.exceptions.InvalidSearchException;
import rs.sep.parking.model.enums.SearchOperator;
import rs.sep.parking.service.ZoneService;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ZoneController.class)
@Import(SecurityConfig.class)
class ZoneControllerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    ZoneService zoneService;

    @MockitoBean
    JwtDecoder jwtDecoder;

    @Test
    void searchIsPublicAndPassesCriteriaToService() throws Exception {
        given(zoneService.search(any())).willReturn(List.of(zoneZ1()));

        search("""
                {"criteria":[{"field":"currency","operator":"EQUALS","value":"RSD"}]}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("Z1"))
                .andExpect(jsonPath("$[0].rule.minParkingMinutes").value(15))
                .andExpect(jsonPath("$[0].tariffs[0].pricePerHour").value(120.00))
                // Times are "HH:mm", not "07:00:00".
                .andExpect(content().string(containsString("\"07:00\"")));

        verify(zoneService).search(List.of(new SearchCriterion("currency", SearchOperator.EQUALS, "RSD")));
    }

    @Test
    void noBodyLoadsEverything() throws Exception {
        given(zoneService.search(any())).willReturn(List.of());

        mvc.perform(post("/api/zones"))
                .andExpect(status().isOk());

        verify(zoneService).search(List.of());
    }

    @Test
    void emptyCriteriaLoadsEverything() throws Exception {
        given(zoneService.search(any())).willReturn(List.of());

        search("""
                {"criteria":[]}""")
                .andExpect(status().isOk());

        verify(zoneService).search(List.of());
    }

    @Test
    void unknownOperatorIsBadRequest() throws Exception {
        search("""
                {"criteria":[{"field":"currency","operator":"BIGGER_THAN","value":"RSD"}]}""")
                .andExpect(status().isBadRequest());

        verify(zoneService, never()).search(any());
    }

    @Test
    void missingOperatorIsBadRequest() throws Exception {
        search("""
                {"criteria":[{"field":"currency","value":"RSD"}]}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("criteria[0].operator"));

        verify(zoneService, never()).search(any());
    }

    @Test
    void nullCriteriaListLoadsEverything() throws Exception {
        given(zoneService.search(any())).willReturn(List.of());

        search("""
                {"criteria":null}""")
                .andExpect(status().isOk());

        verify(zoneService).search(List.of());
    }

    @Test
    void nullCriterionInListIsBadRequest() throws Exception {
        search("""
                {"criteria":[null]}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("criteria[0]"));

        verify(zoneService, never()).search(any());
    }

    @Test
    void blankFieldIsBadRequest() throws Exception {
        search("""
                {"criteria":[{"field":" ","operator":"EQUALS","value":"RSD"}]}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("criteria[0].field"));

        verify(zoneService, never()).search(any());
    }

    @Test
    void invalidSearchFromServiceIsBadRequest() throws Exception {
        given(zoneService.search(any())).willThrow(new InvalidSearchException("curency", "unknown field"));

        search("""
                {"criteria":[{"field":"curency","operator":"EQUALS","value":"EUR"}]}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("curency unknown field"));
    }

    private ResultActions search(String json) throws Exception {
        return mvc.perform(post("/api/zones").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static ZoneResponse zoneZ1() {
        return new ZoneResponse(UUID.randomUUID(), "Z1", "Ekstra zona – Centar", "Centar, Novi Sad", "RSD",
                new RuleResponse(15, 15, false, 0, 0),
                List.of(new TariffResponse(LocalTime.of(7, 0), LocalTime.of(21, 0), new BigDecimal("120.00"))));
    }
}
