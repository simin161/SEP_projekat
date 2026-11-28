package rs.sep.parking.dto;

import rs.sep.parking.model.Vehicle;

import java.util.UUID;

public record VehicleResponse(UUID id, String plateNumber, String label) {
    public static VehicleResponse from(Vehicle vehicle) {
        return new VehicleResponse(vehicle.getId(), vehicle.getPlateNumber(), vehicle.getLabel());
    }
}
