package rs.sep.parking.dto.auth;

public record TokenResponse(String accessToken, String tokenType, long expiresIn) {
}
