package rs.sep.parking.dto;

import jakarta.validation.constraints.Positive;

public record ExtensionRequest(@Positive int durationMinutes) {
}
