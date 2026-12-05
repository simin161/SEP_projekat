package rs.sep.parking.controller;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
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
import rs.sep.parking.dto.VehicleRequest;
import rs.sep.parking.dto.VehicleResponse;
import rs.sep.parking.exceptions.DuplicateFoundException;
import rs.sep.parking.exceptions.NotFoundException;
import rs.sep.parking.service.VehicleService;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static rs.sep.parking.common.constants.ErrorMessages.VEHICLE_EXISTS;
import static rs.sep.parking.common.constants.ErrorMessages.VEHICLE_HAS_HISTORY;

@WebMvcTest(VehicleController.class)
@Import(SecurityConfig.class)
class VehicleControllerTest {

    private static final UUID ANA = UUID.randomUUID();

    @Autowired
    MockMvc mvc;

    @MockitoBean
    VehicleService vehicleService;

    @MockitoBean
    JwtDecoder jwtDecoder;

    @Test
    void listNeedsToken() throws Exception {
        mvc.perform(get("/api/vehicles")).andExpect(status().isUnauthorized());

        verify(vehicleService, never()).findAllByUser(any());
    }

    @Test
    void createNeedsToken() throws Exception {
        mvc.perform(post("/api/vehicles").contentType(MediaType.APPLICATION_JSON).content("""
                        {"plateNumber":"NS123AB"}"""))
                .andExpect(status().isUnauthorized());

        verify(vehicleService, never()).create(any(), any());
    }

    @Test
    void listReturnsVehiclesOfUserFromToken() throws Exception {
        UUID id = UUID.randomUUID();
        given(vehicleService.findAllByUser(ANA)).willReturn(List.of(new VehicleResponse(id, "NS123AB", "Porodični")));

        mvc.perform(get("/api/vehicles").with(signedInAs(ANA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(id.toString()))
                .andExpect(jsonPath("$[0].plateNumber").value("NS123AB"))
                .andExpect(jsonPath("$[0].label").value("Porodični"));

        verify(vehicleService).findAllByUser(ANA);
    }

    @Test
    void createUsesUserFromTokenAndIgnoresUserIdInBody() throws Exception {
        UUID someoneElse = UUID.randomUUID();
        given(vehicleService.create(any(), any())).willReturn(new VehicleResponse(UUID.randomUUID(), "NS123AB", null));

        create("""
                {"plateNumber":"NS123AB","userId":"%s"}""".formatted(someoneElse))
                .andExpect(status().isCreated());

        verify(vehicleService).create(any(), eq(ANA));
    }

    @Test
    void createReturnsSavedVehicle() throws Exception {
        UUID id = UUID.randomUUID();
        given(vehicleService.create(any(), any())).willReturn(new VehicleResponse(id, "NS123AB", "Porodični"));

        create("""
                {"plateNumber":"NS123AB","label":"Porodični"}""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.plateNumber").value("NS123AB"))
                .andExpect(jsonPath("$.label").value("Porodični"));
    }

    @Test
    void plateIsNormalizedBeforeReachingService() throws Exception {
        given(vehicleService.create(any(), any())).willReturn(new VehicleResponse(UUID.randomUUID(), "NS123AB", null));

        create("""
                {"plateNumber":"ns 123-ab"}""")
                .andExpect(status().isCreated());

        ArgumentCaptor<VehicleRequest> request = ArgumentCaptor.forClass(VehicleRequest.class);
        verify(vehicleService).create(request.capture(), eq(ANA));
        assertThat(request.getValue().plateNumber()).isEqualTo("NS123AB");
    }

    @Test
    void foreignAndSerbianLettersAreAllowed() throws Exception {
        given(vehicleService.create(any(), any())).willReturn(new VehicleResponse(UUID.randomUUID(), "ČA123ŠĐ", null));

        create("""
                {"plateNumber":"ča.123.šđ"}""")
                .andExpect(status().isCreated());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",               // blank
            "---",            // blank after normalization
            "A",              // too short
            "ABCDEFGHIJ123",  // 13 characters
            "@@@",            // not letters or digits
            "NS_123"          // underscore is not removed by normalization
    })
    void invalidPlateIsBadRequest(String plate) throws Exception {
        create("""
                {"plateNumber":"%s"}""".formatted(plate))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field").value(org.hamcrest.Matchers.everyItem(
                        org.hamcrest.Matchers.is("plateNumber"))));

        verify(vehicleService, never()).create(any(), any());
    }

    @Test
    void missingPlateIsBadRequestOnPlateField() throws Exception {
        create("""
                {"label":"Porodični"}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("plateNumber"));

        verify(vehicleService, never()).create(any(), any());
    }

    @Test
    void labelLongerThan50IsBadRequest() throws Exception {
        create("""
                {"plateNumber":"NS123AB","label":"%s"}""".formatted("x".repeat(51)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("label"));

        verify(vehicleService, never()).create(any(), any());
    }

    @Test
    void duplicatePlateIsConflict() throws Exception {
        given(vehicleService.create(any(), any())).willThrow(new DuplicateFoundException(VEHICLE_EXISTS));

        create("""
                {"plateNumber":"NS123AB"}""")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(VEHICLE_EXISTS));
    }

    // --- delete ---

    @Test
    void deleteNeedsToken() throws Exception {
        mvc.perform(delete("/api/vehicles/{id}", UUID.randomUUID())).andExpect(status().isUnauthorized());

        verify(vehicleService, never()).delete(any(), any());
    }

    @Test
    void deleteIsNoContentAndUsesUserFromToken() throws Exception {
        UUID id = UUID.randomUUID();

        mvc.perform(delete("/api/vehicles/{id}", id).with(signedInAs(ANA)))
                .andExpect(status().isNoContent());

        verify(vehicleService).delete(id, ANA);
    }

    @Test
    void deleteOfUnknownOrForeignVehicleIsNotFound() throws Exception {
        UUID id = UUID.randomUUID();
        willThrow(new NotFoundException("Vehicle")).given(vehicleService).delete(id, ANA);

        mvc.perform(delete("/api/vehicles/{id}", id).with(signedInAs(ANA)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Vehicle not found"));
    }

    @Test
    void deleteOfVehicleWithHistoryIsConflict() throws Exception {
        UUID id = UUID.randomUUID();
        willThrow(new DuplicateFoundException(VEHICLE_HAS_HISTORY)).given(vehicleService).delete(id, ANA);

        mvc.perform(delete("/api/vehicles/{id}", id).with(signedInAs(ANA)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(VEHICLE_HAS_HISTORY));
    }

    @Test
    void deleteWithMalformedIdIsBadRequest() throws Exception {
        mvc.perform(delete("/api/vehicles/{id}", "not-a-uuid").with(signedInAs(ANA)))
                .andExpect(status().isBadRequest());

        verify(vehicleService, never()).delete(any(), any());
    }

    private ResultActions create(String json) throws Exception {
        return mvc.perform(post("/api/vehicles")
                .with(signedInAs(ANA))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private static RequestPostProcessor signedInAs(UUID userId) {
        return jwt().jwt(token -> token.subject(userId.toString()));
    }
}
