package rs.sep.plugin.crypto.dto;

import java.time.Instant;
import java.util.UUID;

public record InitiateAttemptResponse(
        UUID attemptId,
        String action,
        String qrText,
        Instant expiresAt,
        String payTo,
        String payAmount,
        String payAsset
) {
}
