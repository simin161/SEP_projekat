package rs.sep.parking.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.quality.Strictness;
import rs.sep.parking.common.components.ZoneRuleValidator;
import rs.sep.parking.common.constants.StatusReasons;
import rs.sep.parking.config.ParkingProperties;
import rs.sep.parking.dto.ExtensionOptions;
import rs.sep.parking.dto.ParkingOrderResponse;
import rs.sep.parking.dto.PriceQuote;
import rs.sep.parking.exceptions.DuplicateFoundException;
import rs.sep.parking.exceptions.NotFoundException;
import rs.sep.parking.exceptions.RuleViolationException;
import rs.sep.parking.model.Extension;
import rs.sep.parking.model.ParkingOrder;
import rs.sep.parking.model.ParkingSession;
import rs.sep.parking.model.Vehicle;
import rs.sep.parking.model.Zone;
import rs.sep.parking.model.ZoneRule;
import rs.sep.parking.model.enums.ExtensionStatus;
import rs.sep.parking.model.enums.OrderStatus;
import rs.sep.parking.model.enums.OrderType;
import rs.sep.parking.model.enums.SessionStatus;
import rs.sep.parking.model.enums.StatusEntityType;
import rs.sep.parking.repositories.ExtensionRepository;
import rs.sep.parking.repositories.ParkingOrderRepository;
import rs.sep.parking.repositories.ParkingSessionRepository;
import rs.sep.parking.repositories.ZoneRepository;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.withSettings;

@ExtendWith(MockitoExtension.class)
class ExtensionServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-30T10:00:00Z");
    private static final Instant END = Instant.parse("2026-12-30T10:20:00Z");
    private static final UUID ANA = UUID.randomUUID();
    private static final UUID SESSION_ID = UUID.randomUUID();
    private static final UUID ZONE_ID = UUID.randomUUID();

    @Mock
    ParkingSessionRepository sessions;
    @Mock
    ExtensionRepository extensions;
    @Mock
    ParkingOrderRepository orders;
    @Mock
    ZoneRepository zones;
    @Mock
    ZoneService zoneService;
    @Mock
    StatusHistoryService statusHistoryService;

    ExtensionService service;

    private Zone zone;
    private Vehicle vehicle;
    private ParkingSession session;

    @BeforeEach
    void setUp() {
        service = new ExtensionService(sessions, extensions, orders, zones, zoneService, new ZoneRuleValidator(),
                statusHistoryService, new ParkingProperties(ZoneId.of("Europe/Belgrade"), Duration.ofMinutes(15), Duration.ofMinutes(4)),
                Clock.fixed(NOW, ZoneOffset.UTC));

        // BaseEntity has no id setter, so entities whose id is read are mocks.
        zone = mock(Zone.class, withSettings().strictness(Strictness.LENIENT));
        given(zone.getId()).willReturn(ZONE_ID);
        given(zone.getCode()).willReturn("Z3");
        given(zone.isActive()).willReturn(true);
        given(zone.getRule()).willReturn(ZoneRule.builder().minParkingMinutes(30).maxParkingMinutes(180)
                .parkingStepMinutes(30).extensionsAllowed(true).maxMinutesPerExtension(120).build());
        vehicle = Vehicle.builder().plateNumber("NS123AB").build();
        session = ParkingSession.builder().userId(ANA).zone(zone).vehicle(vehicle).status(SessionStatus.ACTIVE)
                .startAt(END.minus(Duration.ofMinutes(90))).endAt(END).build();
    }

    // --- start ---

    @Test
    void startSavesAnOrderAndAnExtensionOfTheSession() {
        givenLockedSession();
        given(zoneService.quoteExtension(session, 60, NOW)).willReturn(quote(60));
        givenSaved();

        ParkingOrderResponse response = service.start(ANA, SESSION_ID, 60);

        ParkingOrder order = savedOrder();
        assertThat(order.getType()).isEqualTo(OrderType.EXTENSION);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(order.getSession()).isSameAs(session);
        assertThat(order.getUserId()).isEqualTo(ANA);
        assertThat(order.getVehicle()).isSameAs(vehicle);
        assertThat(order.getZone()).isSameAs(zone);
        assertThat(order.getDurationMin()).isEqualTo(60);
        assertThat(order.getAmount()).isEqualTo(new BigDecimal("50.00"));
        assertThat(order.getCurrency()).isEqualTo("RSD");
        assertThat(order.getMerchantOrderId()).isNotBlank();
        assertThat(order.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));

        Extension extension = savedExtension();
        assertThat(extension.getSession()).isSameAs(session);
        assertThat(extension.getOrder()).isSameAs(order);
        assertThat(extension.getDurationMin()).isEqualTo(60);
        assertThat(extension.getPreviousEndAt()).isEqualTo(END);
        assertThat(extension.getInitiatedAt()).isEqualTo(NOW);
        assertThat(extension.getStatus()).isEqualTo(ExtensionStatus.PENDING);

        assertThat(response.type()).isEqualTo(OrderType.EXTENSION);
        assertThat(response.amount()).isEqualTo(new BigDecimal("50.00"));
    }

    @Test
    void orderCannotBePaidLongerThanALatePaymentIsAccepted() {
        session.setEndAt(NOW.plus(Duration.ofMinutes(5)));
        givenLockedSession();
        given(zoneService.quoteExtension(session, 60, NOW)).willReturn(quote(60));
        givenSaved();

        service.start(ANA, SESSION_ID, 60);

        // 5 min to the end and 4 min of grace, less than the usual 15.
        assertThat(savedOrder().getExpiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(9)));
    }

    @Test
    void startDoesNotChangeTheSessionBeforeThePayment() {
        givenLockedSession();
        given(zoneService.quoteExtension(session, 60, NOW)).willReturn(quote(60));
        givenSaved();

        service.start(ANA, SESSION_ID, 60);

        assertThat(session.getEndAt()).isEqualTo(END);
        assertThat(session.getExtensionsCount()).isZero();
    }

    @Test
    void startLeavesATrailForTheOrderAndTheExtension() {
        givenLockedSession();
        given(zoneService.quoteExtension(session, 60, NOW)).willReturn(quote(60));
        givenSaved();

        service.start(ANA, SESSION_ID, 60);

        verify(statusHistoryService).recordPaymentStatusChange(StatusEntityType.ORDER, null, null,
                OrderStatus.PENDING_PAYMENT, StatusReasons.CREATED);
        verify(statusHistoryService).recordPaymentStatusChange(StatusEntityType.EXTENSION, null, null,
                ExtensionStatus.PENDING, StatusReasons.CREATED);
    }

    @Test
    void secondExtensionIsRejectedWhileTheFirstWaitsForPayment() {
        givenLockedSession();
        given(extensions.findBySessionIdAndStatus(SESSION_ID, ExtensionStatus.PENDING))
                .willReturn(Optional.of(Extension.builder().build()));

        assertThatThrownBy(() -> service.start(ANA, SESSION_ID, 60))
                .isInstanceOf(DuplicateFoundException.class)
                .hasMessage(ExtensionService.ALREADY_PENDING);

        verifyNoInteractions(zoneService, orders, statusHistoryService);
    }

    @Test
    void sessionIsLockedBeforeLookingForAPendingExtension() {
        givenLockedSession();
        given(zoneService.quoteExtension(session, 60, NOW)).willReturn(quote(60));
        givenSaved();

        service.start(ANA, SESSION_ID, 60);

        InOrder order = inOrder(sessions, extensions);
        order.verify(sessions).findByIdAndUserIdForUpdate(SESSION_ID, ANA);
        order.verify(extensions).findBySessionIdAndStatus(SESSION_ID, ExtensionStatus.PENDING);
    }

    @Test
    void brokenRuleSavesNothing() {
        givenLockedSession();
        given(zoneService.quoteExtension(session, 45, NOW))
                .willThrow(new RuleViolationException(ZoneRuleValidator.DURATION_STEP, "steps"));

        assertThatThrownBy(() -> service.start(ANA, SESSION_ID, 45)).isInstanceOf(RuleViolationException.class);

        verifyNoInteractions(orders, statusHistoryService);
    }

    @Test
    void someoneElsesSessionIsNotFound() {
        assertThatThrownBy(() -> service.start(ANA, SESSION_ID, 60))
                .isInstanceOf(NotFoundException.class).hasMessage("Session not found");
        assertThatThrownBy(() -> service.quote(ANA, SESSION_ID, 60)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.options(ANA, SESSION_ID)).isInstanceOf(NotFoundException.class);

        verifyNoInteractions(extensions, orders, zoneService);
    }

    // --- options and quote ---

    @Test
    void optionsShowTheStepAndTheLongestExtension() {
        givenOwnSession();
        given(zones.findWithDetailsById(ZONE_ID)).willReturn(Optional.of(zone));

        // 90 of 180 min are bought.
        assertThat(service.options(ANA, SESSION_ID)).isEqualTo(new ExtensionOptions(30, 90, null));
    }

    @Test
    void optionsOfferThePendingOrderInsteadOfANewExtension() {
        givenOwnSession();
        given(zones.findWithDetailsById(ZONE_ID)).willReturn(Optional.of(zone));
        ParkingOrder pending = ParkingOrder.builder().vehicle(vehicle).zone(zone).type(OrderType.EXTENSION)
                .merchantOrderId("m-1").amount(new BigDecimal("50.00")).build();
        given(extensions.findBySessionIdAndStatus(SESSION_ID, ExtensionStatus.PENDING))
                .willReturn(Optional.of(Extension.builder().order(pending).build()));

        ExtensionOptions options = service.options(ANA, SESSION_ID);

        assertThat(options.maxMinutes()).isZero();
        assertThat(options.pendingOrder().amount()).isEqualTo(new BigDecimal("50.00"));
    }

    @Test
    void optionsSayWhyTheSessionCannotBeExtended() {
        session.setStatus(SessionStatus.EXPIRED);
        givenOwnSession();
        given(zones.findWithDetailsById(ZONE_ID)).willReturn(Optional.of(zone));

        assertThatThrownBy(() -> service.options(ANA, SESSION_ID))
                .hasFieldOrPropertyWithValue("code", ZoneRuleValidator.SESSION_NOT_ACTIVE);
    }

    @Test
    void quoteSavesNothing() {
        givenOwnSession();
        given(zoneService.quoteExtension(session, 60, NOW)).willReturn(quote(60));

        assertThat(service.quote(ANA, SESSION_ID, 60)).isEqualTo(quote(60));

        verifyNoInteractions(orders, extensions, statusHistoryService);
    }

    private void givenLockedSession() {
        given(sessions.findByIdAndUserIdForUpdate(SESSION_ID, ANA)).willReturn(Optional.of(session));
    }

    private void givenOwnSession() {
        given(sessions.findByIdAndUserId(SESSION_ID, ANA)).willReturn(Optional.of(session));
    }

    private void givenSaved() {
        given(orders.save(any())).willAnswer(invocation -> invocation.getArgument(0));
        given(extensions.save(any())).willAnswer(invocation -> invocation.getArgument(0));
    }

    private ParkingOrder savedOrder() {
        ArgumentCaptor<ParkingOrder> saved = ArgumentCaptor.forClass(ParkingOrder.class);
        verify(orders).save(saved.capture());
        return saved.getValue();
    }

    private Extension savedExtension() {
        ArgumentCaptor<Extension> saved = ArgumentCaptor.forClass(Extension.class);
        verify(extensions).save(saved.capture());
        return saved.getValue();
    }

    private static PriceQuote quote(int minutes) {
        return new PriceQuote(ZONE_ID, minutes, new BigDecimal("50.00"), "RSD", END,
                END.plus(Duration.ofMinutes(minutes)));
    }
}
