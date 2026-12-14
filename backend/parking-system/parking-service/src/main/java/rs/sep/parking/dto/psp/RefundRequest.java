package rs.sep.parking.dto.psp;

/** Parking -> PSP: vrati novac za placanje porudzbine. PSP proverava da placanje pripada porudzbini. */
public record RefundRequest(String paymentId, String merchantOrderId) {
}
