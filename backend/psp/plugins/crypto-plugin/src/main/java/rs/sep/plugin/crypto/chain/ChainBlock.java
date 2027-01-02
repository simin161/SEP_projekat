package rs.sep.plugin.crypto.chain;

import java.time.Instant;
import java.util.List;

public record ChainBlock(long number, Instant time, List<Transfer> transfers) {
}
