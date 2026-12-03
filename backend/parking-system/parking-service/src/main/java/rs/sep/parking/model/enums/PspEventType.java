package rs.sep.parking.model.enums;

import java.util.Arrays;
import java.util.Optional;
import java.util.Set;

/** Webhook event types the parking system acts on, with their names on the wire. */
public enum PspEventType {

    PAYMENT_SUCCEEDED("payment.succeeded"),
    PAYMENT_FAILED("payment.failed"),
    PAYMENT_EXPIRED("payment.expired");

    /**
     * Types the PSP sends that parking does not act on (yet). They are acknowledged with 200,
     * not rejected: a rejection would make the PSP retry them forever.
     */
    public static final Set<String> IGNORED = Set.of("refund.succeeded");

    private final String wire;

    PspEventType(String wire) {
        this.wire = wire;
    }

    public String wire() {
        return wire;
    }

    public static Optional<PspEventType> fromWire(String wire) {
        return Arrays.stream(values()).filter(type -> type.wire.equals(wire)).findFirst();
    }
}
