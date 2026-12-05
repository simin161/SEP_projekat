package rs.sep.parking.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import rs.sep.parking.dto.VehicleRequest;
import rs.sep.parking.dto.VehicleResponse;
import rs.sep.parking.exceptions.DuplicateFoundException;
import rs.sep.parking.exceptions.NotFoundException;
import rs.sep.parking.model.Vehicle;
import rs.sep.parking.repositories.ParkingOrderRepository;
import rs.sep.parking.repositories.VehicleRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static rs.sep.parking.common.constants.ErrorMessages.VEHICLE_EXISTS;
import static rs.sep.parking.common.constants.ErrorMessages.VEHICLE_HAS_HISTORY;

@ExtendWith(MockitoExtension.class)
class VehicleServiceTest {

    private static final UUID ANA = UUID.randomUUID();

    @Mock
    VehicleRepository vehicleRepository;

    @Mock
    ParkingOrderRepository parkingOrderRepository;

    VehicleService service;

    @BeforeEach
    void setUp() {
        service = new VehicleService(vehicleRepository, parkingOrderRepository);
    }

    @Test
    void createSavesVehicleForGivenUser() {
        given(vehicleRepository.saveAndFlush(any())).willAnswer(invocation -> invocation.getArgument(0));

        service.create(new VehicleRequest("ns 123-ab", "Porodični"), ANA);

        ArgumentCaptor<Vehicle> saved = ArgumentCaptor.forClass(Vehicle.class);
        verify(vehicleRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getUserId()).isEqualTo(ANA);
        assertThat(saved.getValue().getPlateNumber()).isEqualTo("NS123AB");
        assertThat(saved.getValue().getLabel()).isEqualTo("Porodični");
    }

    @Test
    void createReturnsSavedVehicleWithItsId() {
        UUID id = UUID.randomUUID();
        Vehicle saved = savedVehicle(id, "NS123AB", "Porodični");
        given(vehicleRepository.saveAndFlush(any())).willReturn(saved);

        VehicleResponse response = service.create(new VehicleRequest("NS123AB", "Porodični"), ANA);

        assertThat(response).isEqualTo(new VehicleResponse(id, "NS123AB", "Porodični"));
    }

    @Test
    void labelIsOptional() {
        given(vehicleRepository.saveAndFlush(any())).willAnswer(invocation -> invocation.getArgument(0));

        service.create(new VehicleRequest("NS123AB", null), ANA);

        ArgumentCaptor<Vehicle> saved = ArgumentCaptor.forClass(Vehicle.class);
        verify(vehicleRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getLabel()).isNull();
    }

    @Test
    void samePlateForSameUserIsConflict() {
        // The unique constraint (user_id, plate_number) rejects the insert.
        given(vehicleRepository.saveAndFlush(any())).willThrow(new DataIntegrityViolationException("uq_vehicle_user_plate"));

        assertThatThrownBy(() -> service.create(new VehicleRequest("NS123AB", null), ANA))
                .isInstanceOf(DuplicateFoundException.class)
                .hasMessage(VEHICLE_EXISTS);
    }

    @Test
    void findAllByUserReturnsOnlyThatUsersVehiclesInRepositoryOrder() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        List<Vehicle> stored = List.of(
                savedVehicle(first, "BG111AA", null),
                savedVehicle(second, "NS123AB", "Porodični"));
        given(vehicleRepository.findAllByUserIdOrderByPlateNumber(ANA)).willReturn(stored);

        List<VehicleResponse> vehicles = service.findAllByUser(ANA);

        assertThat(vehicles).containsExactly(
                new VehicleResponse(first, "BG111AA", null),
                new VehicleResponse(second, "NS123AB", "Porodični"));
    }

    @Test
    void findAllByUserWithNoVehiclesIsEmpty() {
        given(vehicleRepository.findAllByUserIdOrderByPlateNumber(ANA)).willReturn(List.of());

        assertThat(service.findAllByUser(ANA)).isEmpty();
    }

    // --- delete ---

    @Test
    void deleteRemovesOwnVehicleWithoutHistory() {
        UUID id = UUID.randomUUID();
        Vehicle vehicle = Vehicle.builder().userId(ANA).plateNumber("NS123AB").build();
        given(vehicleRepository.findByIdAndUserId(id, ANA)).willReturn(Optional.of(vehicle));
        given(parkingOrderRepository.existsByVehicleId(id)).willReturn(false);

        service.delete(id, ANA);

        verify(vehicleRepository).delete(vehicle);
        verify(vehicleRepository).flush();
    }

    @Test
    void someoneElsesVehicleIsNotFound() {
        UUID id = UUID.randomUUID();
        given(vehicleRepository.findByIdAndUserId(id, ANA)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.delete(id, ANA))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Vehicle not found");

        verify(vehicleRepository, never()).delete(any());
        verifyNoInteractions(parkingOrderRepository);
    }

    @Test
    void vehicleWithOrdersIsConflict() {
        UUID id = UUID.randomUUID();
        given(vehicleRepository.findByIdAndUserId(id, ANA))
                .willReturn(Optional.of(Vehicle.builder().userId(ANA).plateNumber("NS123AB").build()));
        given(parkingOrderRepository.existsByVehicleId(id)).willReturn(true);

        assertThatThrownBy(() -> service.delete(id, ANA))
                .isInstanceOf(DuplicateFoundException.class)
                .hasMessage(VEHICLE_HAS_HISTORY);

        verify(vehicleRepository, never()).delete(any());
    }

    @Test
    void orderCreatedMeanwhileIsConflictToo() {
        // The check passed, but an order for the vehicle was saved before the delete: the foreign key rejects it.
        UUID id = UUID.randomUUID();
        given(vehicleRepository.findByIdAndUserId(id, ANA))
                .willReturn(Optional.of(Vehicle.builder().userId(ANA).plateNumber("NS123AB").build()));
        given(parkingOrderRepository.existsByVehicleId(id)).willReturn(false);
        willThrow(new DataIntegrityViolationException("parking_order_vehicle_id_fkey")).given(vehicleRepository).flush();

        assertThatThrownBy(() -> service.delete(id, ANA))
                .isInstanceOf(DuplicateFoundException.class)
                .hasMessage(VEHICLE_HAS_HISTORY);
    }

    /** BaseEntity has no id setter, so a saved vehicle (with its generated id) is a mock. */
    private static Vehicle savedVehicle(UUID id, String plate, String label) {
        Vehicle vehicle = mock(Vehicle.class);
        given(vehicle.getId()).willReturn(id);
        given(vehicle.getPlateNumber()).willReturn(plate);
        given(vehicle.getLabel()).willReturn(label);
        return vehicle;
    }
}
