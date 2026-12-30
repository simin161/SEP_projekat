package rs.sep.parking.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.quality.Strictness;
import rs.sep.parking.common.constants.StatusReasons;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import rs.sep.parking.config.ParkingProperties;
import rs.sep.parking.dto.ParkingOrderRequest;
import rs.sep.parking.dto.ParkingOrderResponse;
import rs.sep.parking.dto.PriceQuote;
import rs.sep.parking.exceptions.DuplicateFoundException;
import rs.sep.parking.exceptions.NotFoundException;
import rs.sep.parking.exceptions.RuleViolationException;
import rs.sep.parking.model.ParkingOrder;
import rs.sep.parking.model.Vehicle;
import rs.sep.parking.model.Zone;
import rs.sep.parking.model.enums.OrderStatus;
import rs.sep.parking.model.enums.OrderType;
import rs.sep.parking.model.enums.StatusEntityType;
import rs.sep.parking.repositories.ParkingOrderRepository;
import rs.sep.parking.repositories.ParkingSessionRepository;
import rs.sep.parking.repositories.VehicleRepository;
import rs.sep.parking.repositories.ZoneRepository;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.withSettings;

/**
 * Unit tests with mocked repositories and quote. They check the order of checks and what is saved;
 * that the response can read the zone inside the transaction needs a running service or integration test.
 */
@ExtendWith(MockitoExtension.class)
class ParkingOrderServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-24T19:30:00Z");   // 20:30 in Belgrade
    private static final UUID ANA = UUID.randomUUID();
    private static final UUID VEHICLE_ID = UUID.randomUUID();
    private static final UUID G1 = UUID.fromString("a0000000-0000-0000-0000-000000000004");

    @Mock
    ParkingOrderRepository parkingOrderRepository;

    @Mock
    ParkingSessionRepository parkingSessionRepository;

    @Mock
    VehicleRepository vehicleRepository;

    @Mock
    ZoneRepository zoneRepository;

    @Mock
    ZoneService zoneService;

    @Mock
    StatusHistoryService statusHistoryService;

    ParkingOrderService service;

    private Vehicle anasVehicle;
    private Zone g1;

    @BeforeEach
    void setUp() {
        service = new ParkingOrderService(parkingOrderRepository, parkingSessionRepository, vehicleRepository,
                zoneRepository, zoneService,
                new ParkingProperties(ZoneId.of("Europe/Belgrade"), Duration.ofMinutes(15), Duration.ofMinutes(4)),
                Clock.fixed(NOW, ZoneOffset.UTC), statusHistoryService);

        anasVehicle = entity(Vehicle.class);
        given(anasVehicle.getId()).willReturn(VEHICLE_ID);
        given(anasVehicle.getPlateNumber()).willReturn("NS123AB");

        g1 = entity(Zone.class);
        given(g1.getId()).willReturn(G1);
        given(g1.getName()).willReturn("Garaža Spens");
    }

    // --- success ---

    @Test
    void createsPendingOrderWithFrozenQuote() {
        givenOwnVehicleNotParked();
        givenQuote("100.00", "RSD");
        givenSaveReturnsOrder();

        service.create(request(60), ANA);

        ParkingOrder saved = savedOrder();
        assertThat(saved.getUserId()).isEqualTo(ANA);
        assertThat(saved.getVehicle()).isSameAs(anasVehicle);
        assertThat(saved.getZone()).isSameAs(g1);
        assertThat(saved.getType()).isEqualTo(OrderType.INITIAL);
        assertThat(saved.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(saved.getDurationMin()).isEqualTo(60);
        assertThat(saved.getAmount()).isEqualTo(new BigDecimal("100.00"));
        assertThat(saved.getCurrency()).isEqualTo("RSD");
    }

    @Test
    void expiresFifteenMinutesAfterCreation() {
        givenOwnVehicleNotParked();
        givenQuote("100.00", "RSD");
        givenSaveReturnsOrder();

        service.create(request(60), ANA);

        assertThat(savedOrder().getExpiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));
    }

    @Test
    void merchantOrderIdIsRandomUuidAndDifferentPerOrder() {
        givenOwnVehicleNotParked();
        givenQuote("100.00", "RSD");
        givenSaveReturnsOrder();

        service.create(request(60), ANA);
        service.create(request(60), ANA);

        ArgumentCaptor<ParkingOrder> saved = ArgumentCaptor.forClass(ParkingOrder.class);
        verify(parkingOrderRepository, times(2)).save(saved.capture());
        String first = saved.getAllValues().get(0).getMerchantOrderId();
        String second = saved.getAllValues().get(1).getMerchantOrderId();
        assertThat(UUID.fromString(first).toString()).isEqualTo(first);   // a well-formed UUID
        assertThat(first).isNotEqualTo(second);
    }

    @Test
    void responseShowsZoneNameAndPlate() {
        givenOwnVehicleNotParked();
        givenQuote("100.00", "RSD");
        givenSaveReturnsOrder();

        ParkingOrderResponse response = service.create(request(60), ANA);

        assertThat(response.type()).isEqualTo(OrderType.INITIAL);
        assertThat(response.status()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(response.zoneId()).isEqualTo(G1);
        assertThat(response.zoneName()).isEqualTo("Garaža Spens");
        assertThat(response.vehicleId()).isEqualTo(VEHICLE_ID);
        assertThat(response.plateNumber()).isEqualTo("NS123AB");
        assertThat(response.durationMinutes()).isEqualTo(60);
        assertThat(response.amount()).isEqualTo(new BigDecimal("100.00"));
        assertThat(response.currency()).isEqualTo("RSD");
        assertThat(response.expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));
        assertThat(response.sessionId()).isNull();
    }

    @Test
    void activeSessionCheckAndQuoteUseTheSameMoment() {
        givenOwnVehicleNotParked();
        givenQuote("100.00", "RSD");
        givenSaveReturnsOrder();

        service.create(request(60), ANA);

        verify(parkingSessionRepository).existsActiveForVehicle(VEHICLE_ID, NOW);
        verify(zoneService).quote(G1, 60, NOW);
    }

    @Test
    void creationStartsTheStatusTrail() {
        givenOwnVehicleNotParked();
        givenQuote("100.00", "RSD");
        givenSaveReturnsOrder();

        service.create(request(60), ANA);

        ParkingOrder saved = savedOrder();
        verify(statusHistoryService).recordPaymentStatusChange(StatusEntityType.ORDER, saved.getId(), null, OrderStatus.PENDING_PAYMENT,
                StatusReasons.CREATED);
    }

    // --- payment history ---

    @Test
    void listReturnsOrdersOfTheUserWithPageInfo() {
        Pageable pageable = PageRequest.of(1, 1);
        ParkingOrder unpaid = ParkingOrder.builder()
                .userId(ANA)
                .vehicle(anasVehicle)
                .zone(g1)
                .type(OrderType.INITIAL)
                .status(OrderStatus.EXPIRED)
                .durationMin(60)
                .amount(new BigDecimal("100.00"))
                .currency("RSD")
                .build();
        given(parkingOrderRepository.findAllByUserIdOrderByCreatedAtDesc(ANA, pageable))
                .willReturn(new PageImpl<>(List.of(unpaid), pageable, 3));

        Page<ParkingOrderResponse> page = service.list(ANA, pageable);

        assertThat(page.getTotalElements()).isEqualTo(3);
        assertThat(page.getNumber()).isEqualTo(1);
        ParkingOrderResponse response = page.getContent().getFirst();
        assertThat(response.status()).isEqualTo(OrderStatus.EXPIRED);
        assertThat(response.zoneName()).isEqualTo("Garaža Spens");
        assertThat(response.plateNumber()).isEqualTo("NS123AB");
        assertThat(response.sessionId()).isNull();
    }

    // --- return from payment ---

    @Test
    void getByPaymentReturnsOwnOrder() {
        ParkingOrder order = ParkingOrder.builder()
                .userId(ANA)
                .vehicle(anasVehicle)
                .zone(g1)
                .type(OrderType.INITIAL)
                .status(OrderStatus.COMPLETED)
                .durationMin(60)
                .amount(new BigDecimal("100.00"))
                .currency("RSD")
                .pspPaymentId("p-1")
                .globalTransactionId("GTX-1")
                .build();
        given(parkingOrderRepository.findByPspPaymentIdAndUserId("p-1", ANA)).willReturn(Optional.of(order));

        ParkingOrderResponse response = service.getByPayment(ANA, "p-1");

        assertThat(response.status()).isEqualTo(OrderStatus.COMPLETED);
        assertThat(response.globalTransactionId()).isEqualTo("GTX-1");
        assertThat(response.zoneName()).isEqualTo("Garaža Spens");
        assertThat(response.plateNumber()).isEqualTo("NS123AB");
    }

    @Test
    void getByPaymentOfOtherUserIsNotFound() {
        given(parkingOrderRepository.findByPspPaymentIdAndUserId("p-1", ANA)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.getByPayment(ANA, "p-1"))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Order not found");
    }

    // --- rejections: nothing is saved ---

    @Test
    void someoneElsesVehicleIsNotFound() {
        given(vehicleRepository.findByIdAndUserId(VEHICLE_ID, ANA)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(request(60), ANA))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Vehicle not found");

        verifyNoInteractions(parkingSessionRepository, zoneService, parkingOrderRepository, statusHistoryService);
    }

    @Test
    void alreadyParkedVehicleIsConflict() {
        given(vehicleRepository.findByIdAndUserId(VEHICLE_ID, ANA)).willReturn(Optional.of(anasVehicle));
        given(parkingSessionRepository.existsActiveForVehicle(VEHICLE_ID, NOW)).willReturn(true);

        assertThatThrownBy(() -> service.create(request(60), ANA))
                .isInstanceOf(DuplicateFoundException.class)
                .hasMessage("Vehicle NS123AB already has an active parking session.");

        verifyNoInteractions(zoneService, parkingOrderRepository, statusHistoryService);
    }

    @Test
    void ruleViolationFromQuoteIsPassedThrough() {
        givenOwnVehicleNotParked();
        given(zoneService.quote(any(), anyInt(), any()))
                .willThrow(new RuleViolationException("DURATION_STEP", "In the zone G1 duration goes in steps of 60 min."));

        assertThatThrownBy(() -> service.create(request(90), ANA))
                .isInstanceOf(RuleViolationException.class)
                .hasFieldOrPropertyWithValue("code", "DURATION_STEP");

        verify(parkingOrderRepository, never()).save(any());
    }

    @Test
    void freePeriodFromQuoteIsPassedThrough() {
        givenOwnVehicleNotParked();
        given(zoneService.quote(any(), anyInt(), any()))
                .willThrow(new RuleViolationException(ZoneService.FREE_PERIOD, "Parking in the zone G1 is free during this period."));

        assertThatThrownBy(() -> service.create(request(60), ANA))
                .hasFieldOrPropertyWithValue("code", ZoneService.FREE_PERIOD);

        verify(parkingOrderRepository, never()).save(any());
    }

    @Test
    void unknownZoneFromQuoteIsPassedThrough() {
        givenOwnVehicleNotParked();
        given(zoneService.quote(any(), anyInt(), any())).willThrow(new NotFoundException("Zone"));

        assertThatThrownBy(() -> service.create(request(60), ANA))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Zone not found");

        verify(parkingOrderRepository, never()).save(any());
    }

    // --- helpers ---

    private void givenOwnVehicleNotParked() {
        given(vehicleRepository.findByIdAndUserId(VEHICLE_ID, ANA)).willReturn(Optional.of(anasVehicle));
        given(parkingSessionRepository.existsActiveForVehicle(VEHICLE_ID, NOW)).willReturn(false);
    }

    private void givenQuote(String amount, String currency) {
        given(zoneService.quote(any(), anyInt(), any())).willAnswer(invocation -> {
            int minutes = invocation.getArgument(1);
            Instant start = invocation.getArgument(2);
            return new PriceQuote(invocation.getArgument(0), minutes, new BigDecimal(amount), currency,
                    start, start.plus(Duration.ofMinutes(minutes)));
        });
    }

    private void givenSaveReturnsOrder() {
        given(zoneRepository.getReferenceById(G1)).willReturn(g1);
        given(parkingOrderRepository.save(any())).willAnswer(invocation -> invocation.getArgument(0));
    }

    private ParkingOrder savedOrder() {
        ArgumentCaptor<ParkingOrder> saved = ArgumentCaptor.forClass(ParkingOrder.class);
        verify(parkingOrderRepository).save(saved.capture());
        return saved.getValue();
    }

    private static ParkingOrderRequest request(int minutes) {
        return new ParkingOrderRequest(G1, VEHICLE_ID, minutes);
    }

    /** BaseEntity has no id setter, so entities with an id are mocks; lenient because not every test reads every field. */
    private static <T> T entity(Class<T> type) {
        return mock(type, withSettings().strictness(Strictness.LENIENT));
    }
}
