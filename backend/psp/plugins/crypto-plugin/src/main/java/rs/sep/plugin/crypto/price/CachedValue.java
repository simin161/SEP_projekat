package rs.sep.plugin.crypto.price;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.function.Supplier;

class CachedValue<T> {

    private record Entry<T>(T value, Instant validUntil) {
    }

    private final Supplier<T> source;
    private final Duration timeToLive;
    private final Clock clock;

    private volatile Entry<T> entry;

    CachedValue(Supplier<T> source, Duration timeToLive, Clock clock) {
        this.source = source;
        this.timeToLive = timeToLive;
        this.clock = clock;
    }

    T get() {
        Entry<T> current = entry;
        if (current == null || !clock.instant().isBefore(current.validUntil())) {
            T value = source.get();
            current = new Entry<>(value, clock.instant().plus(timeToLive));
            entry = current;
        }
        return current.value();
    }
}
