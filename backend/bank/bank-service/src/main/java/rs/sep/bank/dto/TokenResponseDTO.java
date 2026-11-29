package rs.sep.bank.dto;

public record TokenResponseDTO(
        String accessToken,
        String tokenType,
        long expiresIn
) {
}