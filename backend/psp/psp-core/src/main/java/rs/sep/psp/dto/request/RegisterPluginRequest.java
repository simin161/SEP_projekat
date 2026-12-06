package rs.sep.psp.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterPluginRequest(
        @NotBlank @Pattern(regexp = "[a-z][a-z0-9-]{1,63}", message = "must be lowercase letters, digits and dashes")
        String code,
        @NotBlank @Size(max = 2048) @Pattern(regexp = CreateMerchantRequest.HTTP_URL,
                message = CreateMerchantRequest.HTTP_URL_MESSAGE)
        String baseUrl,
        @Pattern(regexp = "([0-9A-Fa-f]{2}:?){31}[0-9A-Fa-f]{2}", message = "must be a SHA-256 fingerprint")
        String certFingerprint) {
}
