package rs.sep.psp.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import static rs.sep.psp.dto.request.CreateMerchantRequest.HTTP_URL;
import static rs.sep.psp.dto.request.CreateMerchantRequest.HTTP_URL_MESSAGE;

public record MerchantSettingsRequest(
        @NotBlank @Size(max = 2048) @Pattern(regexp = HTTP_URL, message = HTTP_URL_MESSAGE) String webhookUrl,
        @NotBlank @Size(max = 2048) @Pattern(regexp = HTTP_URL, message = HTTP_URL_MESSAGE) String successUrl,
        @NotBlank @Size(max = 2048) @Pattern(regexp = HTTP_URL, message = HTTP_URL_MESSAGE) String failedUrl,
        @NotBlank @Size(max = 2048) @Pattern(regexp = HTTP_URL, message = HTTP_URL_MESSAGE) String errorUrl) {
}
