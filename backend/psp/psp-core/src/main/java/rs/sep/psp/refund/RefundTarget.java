package rs.sep.psp.refund;

import java.util.UUID;

/** Uspesan pokusaj koji treba vratiti i adresa plug-ina koji ga je obradio. */
public record RefundTarget(UUID attemptId, String pluginBaseUrl) {
}
