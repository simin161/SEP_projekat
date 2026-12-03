package rs.sep.psp.util;

import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.util.Base64;

@Component
public class TokenGenerator {

    private static final String LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz";
    private static final String DIGITS = "23456789";
    private static final String MERCHANT_ID_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int TEMPORARY_PASSWORD_LENGTH = 16;
    private static final int MERCHANT_ID_LENGTH = 12;

    private final SecureRandom random = new SecureRandom();

    public String sessionToken() {
        return randomBase64Url(32);
    }

    public String apiSecret() {
        return randomBase64Url(32);
    }

    public String merchantId() {
        return "MER-" + randomFrom(MERCHANT_ID_CHARS, MERCHANT_ID_LENGTH);
    }

    public String temporaryPassword() {
        String password;
        do {
            password = randomFrom(LETTERS + DIGITS, TEMPORARY_PASSWORD_LENGTH);
        } while (password.chars().noneMatch(Character::isLetter) || password.chars().noneMatch(Character::isDigit));
        return password;
    }

    private String randomBase64Url(int bytes) {
        byte[] buffer = new byte[bytes];
        random.nextBytes(buffer);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buffer);
    }

    private String randomFrom(String alphabet, int length) {
        StringBuilder builder = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            builder.append(alphabet.charAt(random.nextInt(alphabet.length())));
        }
        return builder.toString();
    }
}
