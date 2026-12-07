package rs.sep.parking.controller;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import rs.sep.parking.config.SecurityConfig;
import rs.sep.parking.dto.ParkingOrderRequest;
import rs.sep.parking.dto.ParkingOrderResponse;
import rs.sep.parking.dto.PaymentStartResponse;
import rs.sep.parking.exceptions.DuplicateFoundException;
import rs.sep.parking.exceptions.NotFoundException;
import rs.sep.parking.exceptions.PspUnavailableException;
import rs.sep.parking.exceptions.RuleViolationException;
import rs.sep.parking.model.enums.OrderStatus;
import rs.sep.parking.model.enums.OrderType;
import rs.sep.parking.service.ParkingOrderService;
import rs.sep.parking.service.PaymentService;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ParkingOrderController.class)
@Import(SecurityConfig.class)
class ParkingOrderControllerTest {

    private static final UUID ANA = UUID.randomUUID();
    private static final UUID G1 = UUID.fromString("a0000000-0000-0000-0000-000000000004");
    private static final UUID VEHICLE_ID = UUID.randomUUID();
    private static final UUID ORDER_ID = UUID.randomUUID();

    @Autowired
    MockMvc mvc;

    @MockitoBean
    ParkingOrderService parkingOrderService;

    @MockitoBean
    PaymentService paymentService;

    // SecurityConfig turns on the JWT resource server, which needs a decoder bean. jwt() below bypasses it.
    @MockitoBean
    JwtDecoder jwtDecoder;

    // --- authentication and ownership ---

    @Test
    void createNeedsToken() throws Exception {
        mvc.perform(post("/api/parking-orders").contentType(MediaType.APPLICATION_JSON).content(validBody()))
                .andExpect(status().isUnauthorized());

        verify(parkingOrderService, never()).create(any(), any());
    }

    @Test
    void createUsesUserFromToken() throws Exception {
        given(parkingOrderService.create(any(), any())).willReturn(pendingOrder());

        create(validBody()).andExpect(status().isCreated());

        verify(parkingOrderService).create(new ParkingOrderRequest(G1, VEHICLE_ID, 60), ANA);
    }

    @Test
    void userIdInBodyIsIgnored() throws Exception {
        given(parkingOrderService.create(any(), any())).willReturn(pendingOrder());

        create("""
                {"zoneId":"%s","vehicleId":"%s","durationMinutes":60,"userId":"%s"}"""
                .formatted(G1, VEHICLE_ID, UUID.randomUUID()))
                .andExpect(status().isCreated());

        verify(parkingOrderService).create(any(), eq(ANA));
    }

    // --- success ---

    @Test
    void createReturnsPendingOrder() throws Exception {
        ParkingOrderResponse order = pendingOrder();
        given(parkingOrderService.create(any(), any())).willReturn(order);

        create(validBody())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(order.id().toString()))
                .andExpect(jsonPath("$.type").value("INITIAL"))
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.zoneId").value(G1.toString()))
                .andExpect(jsonPath("$.zoneName").value("Garaža Spens"))
                .andExpect(jsonPath("$.vehicleId").value(VEHICLE_ID.toString()))
                .andExpect(jsonPath("$.plateNumber").value("NS123AB"))
                .andExpect(jsonPath("$.durationMinutes").value(60))
                .andExpect(jsonPath("$.amount").value(100.00))
                .andExpect(jsonPath("$.currency").value("RSD"))
                .andExpect(jsonPath("$.expiresAt").value("2026-11-24T19:45:00Z"))
                .andExpect(jsonPath("$.sessionId").isEmpty())
                .andExpect(jsonPath("$.globalTransactionId").isEmpty())
                .andExpect(jsonPath("$.userId").doesNotExist());
    }

    // --- payment history ---

    @Test
    void listNeedsToken() throws Exception {
        mvc.perform(get("/api/parking-orders")).andExpect(status().isUnauthorized());

        verify(parkingOrderService, never()).list(any(), any());
    }

    @Test
    void listReturnsAPageOfTheTokenUser() throws Exception {
        ParkingOrderResponse order = pendingOrder();
        given(parkingOrderService.list(eq(ANA), any()))
                .willReturn(new PageImpl<>(List.of(order), PageRequest.of(0, 20), 1));

        mvc.perform(get("/api/parking-orders").with(signedInAs(ANA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(order.id().toString()))
                .andExpect(jsonPath("$.content[0].type").value("INITIAL"))
                .andExpect(jsonPath("$.content[0].status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.page.totalElements").value(1));

        verify(parkingOrderService).list(ANA, PageRequest.of(0, 20));
    }

    @Test
    void listShowsTransactionIdOfPaidOrder() throws Exception {
        UUID sessionId = UUID.randomUUID();
        ParkingOrderResponse paid = new ParkingOrderResponse(UUID.randomUUID(), OrderType.INITIAL,
                OrderStatus.COMPLETED, G1, "Garaža Spens", VEHICLE_ID, "NS123AB", 60, new BigDecimal("100.00"),
                "RSD", Instant.parse("2026-11-24T19:45:00Z"), sessionId, "GTX-1",
                Instant.parse("2026-11-24T19:30:00Z"));
        given(parkingOrderService.list(eq(ANA), any()))
                .willReturn(new PageImpl<>(List.of(paid), PageRequest.of(0, 20), 1));

        mvc.perform(get("/api/parking-orders").with(signedInAs(ANA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].status").value("COMPLETED"))
                .andExpect(jsonPath("$.content[0].sessionId").value(sessionId.toString()))
                .andExpect(jsonPath("$.content[0].globalTransactionId").value("GTX-1"));
    }

    @Test
    void listPassesRequestedPageAndIgnoresSort() throws Exception {
        given(parkingOrderService.list(eq(ANA), any())).willReturn(Page.empty());

        mvc.perform(get("/api/parking-orders").param("page", "1").param("size", "5").param("sort", "userId,asc")
                        .with(signedInAs(ANA)))
                .andExpect(status().isOk());

        verify(parkingOrderService).list(ANA, PageRequest.of(1, 5));
    }

    // --- return from payment ---

    @Test
    void getByPaymentNeedsToken() throws Exception {
        mvc.perform(get("/api/parking-orders/by-payment/{paymentId}", "p-1")).andExpect(status().isUnauthorized());

        verify(parkingOrderService, never()).getByPayment(any(), any());
    }

    @Test
    void getByPaymentUsesUserFromToken() throws Exception {
        given(parkingOrderService.getByPayment(ANA, "p-1")).willReturn(pendingOrder());

        mvc.perform(get("/api/parking-orders/by-payment/{paymentId}", "p-1").with(signedInAs(ANA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"));

        verify(parkingOrderService).getByPayment(ANA, "p-1");
    }

    @Test
    void getByPaymentUnknownIs404() throws Exception {
        given(parkingOrderService.getByPayment(ANA, "p-9")).willThrow(new NotFoundException("Order"));

        mvc.perform(get("/api/parking-orders/by-payment/{paymentId}", "p-9").with(signedInAs(ANA)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Order not found"));
    }

    // --- invalid request body → 400, service not called ---

    @Test
    void missingZoneIsBadRequest() throws Exception {
        create("""
                {"vehicleId":"%s","durationMinutes":60}""".formatted(VEHICLE_ID))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("zoneId"));

        verify(parkingOrderService, never()).create(any(), any());
    }

    @Test
    void missingVehicleIsBadRequest() throws Exception {
        create("""
                {"zoneId":"%s","durationMinutes":60}""".formatted(G1))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("vehicleId"));

        verify(parkingOrderService, never()).create(any(), any());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -15})
    void nonPositiveDurationIsBadRequest(int minutes) throws Exception {
        create("""
                {"zoneId":"%s","vehicleId":"%s","durationMinutes":%d}""".formatted(G1, VEHICLE_ID, minutes))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("durationMinutes"));

        verify(parkingOrderService, never()).create(any(), any());
    }

    @Test
    void missingDurationIsBadRequest() throws Exception {
        // An absent int becomes 0, which @Positive rejects.
        create("""
                {"zoneId":"%s","vehicleId":"%s"}""".formatted(G1, VEHICLE_ID))
                .andExpect(status().isBadRequest());

        verify(parkingOrderService, never()).create(any(), any());
    }

    @Test
    void malformedIdIsBadRequest() throws Exception {
        create("""
                {"zoneId":"not-a-uuid","vehicleId":"%s","durationMinutes":60}""".formatted(VEHICLE_ID))
                .andExpect(status().isBadRequest());

        verify(parkingOrderService, never()).create(any(), any());
    }

    // --- errors from the service ---

    @Test
    void unknownOrForeignVehicleIs404() throws Exception {
        given(parkingOrderService.create(any(), any())).willThrow(new NotFoundException("Vehicle"));

        create(validBody())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Vehicle not found"));
    }

    @Test
    void alreadyParkedVehicleIs409() throws Exception {
        given(parkingOrderService.create(any(), any())).willThrow(
                new DuplicateFoundException("Vehicle NS123AB already has an active parking session."));

        create(validBody())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Vehicle NS123AB already has an active parking session."));
    }

    @Test
    void zoneRuleViolationIs422WithCode() throws Exception {
        given(parkingOrderService.create(any(), any())).willThrow(
                new RuleViolationException("DURATION_STEP", "In the zone G1 duration goes in steps of 60 min."));

        create(validBody())
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("DURATION_STEP"))
                .andExpect(jsonPath("$.detail").value("In the zone G1 duration goes in steps of 60 min."));
    }

    // --- starting payment ---

    @Test
    void startPaymentNeedsToken() throws Exception {
        mvc.perform(post("/api/parking-orders/{id}/payment", ORDER_ID))
                .andExpect(status().isUnauthorized());

        verify(paymentService, never()).start(any(), any());
    }

    @Test
    void startPaymentReturnsCheckoutUrlForUserFromToken() throws Exception {
        given(paymentService.start(ANA, ORDER_ID))
                .willReturn(new PaymentStartResponse("p-1", "https://psp.test/checkout/p-1"));

        mvc.perform(post("/api/parking-orders/{id}/payment", ORDER_ID).with(signedInAs(ANA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentId").value("p-1"))
                .andExpect(jsonPath("$.checkoutUrl").value("https://psp.test/checkout/p-1"));

        verify(paymentService).start(ANA, ORDER_ID);
    }

    @Test
    void startPaymentForUnknownOrForeignOrderIs404() throws Exception {
        given(paymentService.start(any(), any())).willThrow(new NotFoundException("Order"));

        mvc.perform(post("/api/parking-orders/{id}/payment", ORDER_ID).with(signedInAs(ANA)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Order not found"));
    }

    @Test
    void startPaymentForOrderNotPendingIs409() throws Exception {
        given(paymentService.start(any(), any())).willThrow(new DuplicateFoundException("Order is not waiting for payment."));

        mvc.perform(post("/api/parking-orders/{id}/payment", ORDER_ID).with(signedInAs(ANA)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Order is not waiting for payment."));
    }

    @Test
    void pspOutageIs503WithGenericMessage() throws Exception {
        given(paymentService.start(any(), any())).willThrow(new PspUnavailableException("PSP answered 502"));

        mvc.perform(post("/api/parking-orders/{id}/payment", ORDER_ID).with(signedInAs(ANA)))
                .andExpect(status().isServiceUnavailable())
                // the PSP's own error text is not passed to the driver
                .andExpect(jsonPath("$.detail").value("Payment service is temporarily unavailable. Please try again."));
    }

    @Test
    void malformedOrderIdIs400() throws Exception {
        mvc.perform(post("/api/parking-orders/{id}/payment", "not-a-uuid").with(signedInAs(ANA)))
                .andExpect(status().isBadRequest());

        verify(paymentService, never()).start(any(), any());
    }

    // --- helpers ---

    private ResultActions create(String json) throws Exception {
        return mvc.perform(post("/api/parking-orders")
                .with(signedInAs(ANA))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private static String validBody() {
        return """
                {"zoneId":"%s","vehicleId":"%s","durationMinutes":60}""".formatted(G1, VEHICLE_ID);
    }

    private static ParkingOrderResponse pendingOrder() {
        return new ParkingOrderResponse(UUID.randomUUID(), OrderType.INITIAL, OrderStatus.PENDING_PAYMENT, G1,
                "Garaža Spens", VEHICLE_ID, "NS123AB", 60, new BigDecimal("100.00"), "RSD",
                Instant.parse("2026-11-24T19:45:00Z"), null, null, Instant.parse("2026-11-24T19:30:00Z"));
    }

    private static RequestPostProcessor signedInAs(UUID userId) {
        return jwt().jwt(token -> token.subject(userId.toString()));
    }
}
