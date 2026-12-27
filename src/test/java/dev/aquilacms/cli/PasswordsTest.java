package dev.aquilacms.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Queue;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;

class PasswordsTest {

    /** What the "user" types, line by line, and every line the prompt handed out, to see that it is wiped. */
    private final Queue<char[]> typed = new ArrayDeque<>();
    private final List<char[]> handedOut = new ArrayList<>();
    private final List<String> messages = new ArrayList<>();

    private char[] ask(String... lines) {
        for (String line : lines) {
            typed.add(line.toCharArray());
        }
        return Passwords.ask(prompt -> {
            char[] line = typed.poll();
            if (line != null) {
                handedOut.add(line);
            }
            return line;
        }, messages::add);
    }

    @Test
    void theHashIsBcryptAndMatches() {
        for (String password : List.of("secret-pw", "p@ss \"word\" $1: #x", "Zoë's 店 ${HOME} \\")) {
            String hash = Passwords.hash(password);

            assertThat(hash).startsWith("{bcrypt}$2");
            assertThat(PasswordEncoderFactories.createDelegatingPasswordEncoder().matches(password, hash)).isTrue();
        }
    }

    @Test
    void twoHashesOfOnePasswordDiffer() {
        assertThat(Passwords.hash("secret-pw")).isNotEqualTo(Passwords.hash("secret-pw"));
    }

    @Test
    void aShortPasswordIsRefused() {
        assertThatThrownBy(() -> Passwords.hash("1234567"))
                .isInstanceOf(UsageError.class)
                .hasMessageContaining("8")
                .hasMessageNotContaining("1234567");
        assertThat(Passwords.hash("12345678")).isNotEmpty();
    }

    /** bcrypt reads 72 bytes, and a letter outside ASCII takes more than one. */
    @Test
    void aPasswordTooLongForBcryptIsRefused() {
        assertThat(Passwords.hash("a".repeat(72))).isNotEmpty();
        for (String tooLong : List.of("a".repeat(73), "é".repeat(37))) {
            assertThatThrownBy(() -> Passwords.hash(tooLong))
                    .isInstanceOf(UsageError.class)
                    .hasMessageContaining("72")
                    .hasMessageNotContaining(tooLong);
        }
    }

    @Test
    void noTerminalIsRefused() {
        assertThatThrownBy(() -> Passwords.ask(null))
                .isInstanceOf(UsageError.class)
                .hasMessage("No terminal to ask for a password. Give one with --password.");
    }

    @Test
    void askReturnsWhatWasTypedTwiceAndWipesTheSecondCopy() {
        assertThat(ask("secret-pw", "secret-pw")).isEqualTo("secret-pw".toCharArray());

        assertThat(handedOut.get(1)).containsOnly('\0');
    }

    @Test
    void aMismatchAsksAgain() {
        assertThat(ask("secret-pw", "secret-pq", "secret-pw", "secret-pw")).isEqualTo("secret-pw".toCharArray());

        assertThat(messages).hasSize(1);
        assertThat(handedOut.subList(0, 2)).allSatisfy(line -> assertThat(line).containsOnly('\0'));
    }

    @Test
    void threeMismatchesAreEnough() {
        assertThatThrownBy(() -> ask("one-one-1", "two-two-2", "one-one-1", "two-two-2", "one-one-1", "two-two-2",
                "never-read", "never-read")).isInstanceOf(UsageError.class);

        assertThat(typed).hasSize(2);
        assertThat(handedOut).allSatisfy(line -> assertThat(line).containsOnly('\0'));
    }

    /** Ctrl-D: the terminal has no more input. */
    @Test
    void endOfInputIsRefused() {
        assertThatThrownBy(() -> ask()).isInstanceOf(UsageError.class);
        assertThatThrownBy(() -> ask("secret-pw")).isInstanceOf(UsageError.class);
        assertThat(Arrays.equals(handedOut.get(0), new char[9])).isTrue();
    }
}
