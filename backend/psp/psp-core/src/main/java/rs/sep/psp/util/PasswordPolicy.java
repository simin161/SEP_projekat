package rs.sep.psp.util;

import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import rs.sep.psp.exception.ValidationException;

import java.nio.charset.StandardCharsets;
import java.util.Collection;

@Component
@RequiredArgsConstructor
public class PasswordPolicy {

    public static final int MIN_LENGTH = 12;
    // BCryptPasswordEncoder.encode throws for longer input.
    public static final int MAX_BYTES = 72;
    public static final int REMEMBERED_PASSWORDS = 4;

    private final PasswordEncoder passwordEncoder;

    public void validate(String newPassword, Collection<String> recentHashes) {
        if (newPassword.length() < MIN_LENGTH) {
            throw new ValidationException("password.tooShort",
                    "Password must be at least " + MIN_LENGTH + " characters long");
        }
        if (newPassword.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw new ValidationException("password.tooLong",
                    "Password must be at most " + MAX_BYTES + " bytes long");
        }
        if (newPassword.chars().noneMatch(Character::isLetter) || newPassword.chars().noneMatch(Character::isDigit)) {
            throw new ValidationException("password.lettersAndDigits",
                    "Password must contain both letters and digits");
        }
        if (recentHashes.stream().anyMatch(hash -> passwordEncoder.matches(newPassword, hash))) {
            throw new ValidationException("password.recentlyUsed",
                    "Password must differ from your last " + REMEMBERED_PASSWORDS + " passwords");
        }
    }
}
