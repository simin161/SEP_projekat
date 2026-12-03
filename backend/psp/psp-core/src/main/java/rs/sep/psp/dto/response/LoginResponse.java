package rs.sep.psp.dto.response;

import rs.sep.psp.security.SessionScope;

public record LoginResponse(String token, SessionScope next) {
}
