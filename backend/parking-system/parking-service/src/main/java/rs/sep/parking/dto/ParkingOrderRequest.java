package rs.sep.parking.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.util.UUID;

public record ParkingOrderRequest(@NotNull UUID zoneId, @NotNull UUID vehicleId, @Positive int durationMinutes) {}
