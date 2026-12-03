package rs.sep.psp.security;

import rs.sep.psp.model.enums.Role;

import java.util.UUID;

public record CurrentUser(UUID userId, Role role, UUID merchantId, SessionScope scope, String sessionKey) {
}
