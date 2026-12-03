package rs.sep.psp.util;

import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class TokenGeneratorTest {

    private final TokenGenerator generator = new TokenGenerator();

    @RepeatedTest(200)
    void temporaryPasswordMeetsThePasswordPolicy() {
        String password = generator.temporaryPassword();

        assertThat(password).hasSize(16);
        assertThat(password.chars().anyMatch(Character::isLetter)).isTrue();
        assertThat(password.chars().anyMatch(Character::isDigit)).isTrue();
    }

    @Test
    void sessionTokensAreUnguessableAndUnique() {
        Set<String> tokens = new HashSet<>();
        IntStream.range(0, 1000).forEach(i -> tokens.add(generator.sessionToken()));

        assertThat(tokens).hasSize(1000);
        assertThat(tokens.iterator().next()).hasSize(43).matches("[A-Za-z0-9_-]+");
    }

    @Test
    void merchantIdHasAReadableFormat() {
        assertThat(generator.merchantId()).matches("MER-[A-Z2-9]{12}");
    }
}
