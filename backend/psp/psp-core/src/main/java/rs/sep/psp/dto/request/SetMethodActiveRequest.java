package rs.sep.psp.dto.request;

import jakarta.validation.constraints.NotNull;

public record SetMethodActiveRequest(@NotNull Boolean active) {
}
