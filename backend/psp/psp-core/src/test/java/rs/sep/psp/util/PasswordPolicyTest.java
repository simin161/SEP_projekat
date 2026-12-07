package rs.sep.psp.util;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import rs.sep.psp.exception.ValidationException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PasswordPolicyTest {

    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private final PasswordPolicy policy = new PasswordPolicy(encoder);

    @Test
    void acceptsTwelveCharactersWithLettersAndDigits() {
        assertThatCode(() -> policy.validate("abcdefghij12", List.of())).doesNotThrowAnyException();
    }

    @Test
    void rejectsElevenCharacters() {
        assertRejected("abcdefghi12", List.of(), "password.tooShort");
    }

    @Test
    void acceptsExactly72Bytes() {
        assertThatCode(() -> policy.validate("a1".repeat(36), List.of())).doesNotThrowAnyException();
    }

    @Test
    void rejectsMoreThan72BytesBecauseBcryptCannotHashThem() {
        assertRejected("a1".repeat(36) + "x", List.of(), "password.tooLong");
    }

    @Test
    void countsBytesNotCharacters() {
        assertRejected("š1".repeat(25), List.of(), "password.tooLong");
    }

    @Test
    void rejectsLettersOnly() {
        assertRejected("abcdefghijklmn", List.of(), "password.lettersAndDigits");
    }

    @Test
    void rejectsDigitsOnly() {
        assertRejected("12345678901234", List.of(), "password.lettersAndDigits");
    }

    @Test
    void rejectsAnyOfTheRecentPasswords() {
        List<String> recent = List.of(encoder.encode("current12345"), encoder.encode("previous12345"));

        assertRejected("current12345", recent, "password.recentlyUsed");
        assertRejected("previous12345", recent, "password.recentlyUsed");
    }

    private void assertRejected(String password, List<String> recent, String code) {
        assertThatThrownBy(() -> policy.validate(password, recent))
                .isInstanceOf(ValidationException.class)
                .hasFieldOrPropertyWithValue("code", code);
    }
}
