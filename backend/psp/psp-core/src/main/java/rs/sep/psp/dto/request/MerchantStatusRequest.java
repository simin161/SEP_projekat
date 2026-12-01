package rs.sep.psp.dto.request;

import jakarta.validation.constraints.NotNull;
import rs.sep.psp.model.enums.MerchantStatus;

public record MerchantStatusRequest(@NotNull MerchantStatus status) {
}
