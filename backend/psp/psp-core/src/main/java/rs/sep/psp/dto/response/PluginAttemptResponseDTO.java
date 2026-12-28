package rs.sep.psp.dto.response;

import java.time.Instant;

public record PluginAttemptResponseDTO(
        String attemptId,
        String action,
        String redirectUrl,
        String qrText,
        String qrImage,
        Instant expiresAt,
        String payTo,
        String payAmount,
        String payAsset
) {
}
