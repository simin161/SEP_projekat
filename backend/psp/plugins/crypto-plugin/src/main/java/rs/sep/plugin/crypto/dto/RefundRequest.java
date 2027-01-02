package rs.sep.plugin.crypto.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record RefundRequest(@NotNull UUID refundId, @NotNull UUID attemptId) {
}
