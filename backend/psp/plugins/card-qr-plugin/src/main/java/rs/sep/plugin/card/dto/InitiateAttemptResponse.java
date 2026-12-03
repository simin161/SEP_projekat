package rs.sep.plugin.card.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * Plug-in -> PSP core: sta checkout treba da uradi sa kupcem.
 * REDIRECT: preusmeri na redirectUrl (forma banke za karticu).
 * SHOW_QR: prikazi qrImage (PNG, Base64) i cekaj konacan status.
 */
public record InitiateAttemptResponse(
        UUID attemptId,
        Action action,
        String redirectUrl,
        String qrText,
        String qrImage,
        Instant expiresAt
) {

    public enum Action {
        REDIRECT,
        SHOW_QR
    }
}
