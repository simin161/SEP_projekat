package rs.sep.plugin.crypto.model;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum CryptoPaymentStatus {
    AWAITING("PENDING"),
    CONFIRMED("SUCCEEDED"),
    FAILED("FAILED"),
    EXPIRED("EXPIRED");

    private final String pspStatus;
}
