package rs.sep.plugin.card.bank;

import rs.sep.plugin.card.model.PaymentMethod;

import java.time.Instant;

/** Odgovor banke 201: za CARD je popunjen paymentUrl, za IPS_QR qrText i qrImage. */
public record BankCreateFormResponse(
        String paymentId,
        PaymentMethod method,
        Instant expiresAt,
        String qrText,
        String qrImage,
        String paymentUrl
) {
}
