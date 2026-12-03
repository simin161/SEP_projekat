package rs.sep.psp.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ProviderSettingsRequest(@NotBlank @Size(max = 255) String providerMerchantId) {
}
