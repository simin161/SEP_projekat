package rs.sep.parking.service;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import rs.sep.parking.dto.VehicleRequest;
import rs.sep.parking.dto.VehicleResponse;
import rs.sep.parking.exceptions.DuplicateFoundException;
import rs.sep.parking.model.Vehicle;
import rs.sep.parking.repositories.VehicleRepository;

import java.util.List;
import java.util.UUID;

import static rs.sep.parking.common.constants.ErrorMessages.VEHICLE_EXISTS;

@Service
@RequiredArgsConstructor
public class VehicleService {

    private final VehicleRepository vehicleRepository;


    public VehicleResponse create(@Valid VehicleRequest request, UUID userId) {
       Vehicle vehicle = Vehicle.builder()
               .userId(userId)
               .plateNumber(request.plateNumber())
               .label(request.label())
               .build();
        try {
            return VehicleResponse.from(vehicleRepository.saveAndFlush(vehicle));
        } catch (DataIntegrityViolationException e) {
            throw new DuplicateFoundException(VEHICLE_EXISTS);
        }
    }

    public List<VehicleResponse> findAllByUser(UUID userId) {
        return vehicleRepository.findAllByUserIdOrderByPlateNumber(userId).stream().map(VehicleResponse::from).toList();
    }
}
