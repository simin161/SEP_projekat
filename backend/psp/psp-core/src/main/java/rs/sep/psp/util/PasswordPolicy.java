package rs.sep.psp.util;

import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import rs.sep.psp.exception.ValidationException;

import java.util.Collection;

@Component
@RequiredArgsConstructor
public class PasswordPolicy {

    public static final int MIN_LENGTH = 12;
    public static final int MAX_LENGTH = 128;
    public static final int REMEMBERED_PASSWORDS = 4;

    private final PasswordEncoder passwordEncoder;

    public void validate(String newPassword, Collection<String> recentHashes) {
        if (newPassword.length() < MIN_LENGTH) {
            throw new ValidationException("password.tooShort",
                    "Password must be at least " + MIN_LENGTH + " characters long");
        }
        if (newPassword.length() > MAX_LENGTH) {
            throw new ValidationException("password.tooLong",
                    "Password must be at most " + MAX_LENGTH + " characters long");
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
