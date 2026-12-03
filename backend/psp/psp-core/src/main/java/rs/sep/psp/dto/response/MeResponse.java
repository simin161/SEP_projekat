package rs.sep.psp.dto.response;

import rs.sep.psp.model.enums.Role;
import rs.sep.psp.security.SessionScope;

import java.util.UUID;

public record MeResponse(UUID id, String email, Role role, UUID merchantId, SessionScope scope, boolean mfaEnabled) {
}
