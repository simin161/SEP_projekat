package rs.sep.psp.dto.response;

public record MfaSetupResponse(String secret, String otpauthUri) {
}
