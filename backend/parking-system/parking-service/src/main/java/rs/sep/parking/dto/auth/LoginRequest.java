package rs.sep.parking.dto.auth;

import jakarta.validation.constraints.NotBlank;

import java.util.Locale;

public record LoginRequest(@NotBlank String email, @NotBlank String password) {

    public LoginRequest {
        email = email == null ? null : email.strip().toLowerCase(Locale.ROOT);
    }

    @Override
    public String toString() {
        return "LoginRequest[email=" + email + "]";
    }
}
