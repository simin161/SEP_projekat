package rs.sep.parking.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Locale;

public record VehicleRequest(@NotBlank @Pattern(regexp = "^[A-ZČĆŽŠĐ0-9]{2,12}$", message = "must be 2–12 letters or digits") String plateNumber,
                             @Size(max=50) String label) {
    public VehicleRequest {
        plateNumber = plateNumber == null ? null : plateNumber.toUpperCase(Locale.ROOT).replaceAll("[\\s.\\-]", "");
    }
}
