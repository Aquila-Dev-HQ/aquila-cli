package dev.aquilacms.cli;

import java.io.Console;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.function.Consumer;
import java.util.function.Function;

import org.springframework.security.crypto.factory.PasswordEncoderFactories;

/** The admin's password: asks for it, and turns it into the hash that a site's settings hold. */
final class Passwords {

    private static final int SHORTEST = 8;
    /** bcrypt reads no more than this many bytes. */
    private static final int LONGEST_BYTES = 72;
    private static final int ATTEMPTS = 3;

    private Passwords() {
    }

    /**
     * The hash of a password, as the CMS reads it: <code>{bcrypt}$2a$...</code>. The CMS's own {@code HashPassword}
     * makes it the same way: a bcrypt hash with the name of the method put in front, so that Spring Security knows how
     * to check it. A password that is too short or too long is a {@link UsageError}.
     *
     * @param raw a String, or a {@link CharBuffer} around typed characters
     */
    static String hash(CharSequence raw) {
        if (raw.length() < SHORTEST) {
            throw new UsageError("The password is too short: it needs at least " + SHORTEST + " characters.");
        }
        ByteBuffer bytes = StandardCharsets.UTF_8.encode(CharBuffer.wrap(raw));
        int length = bytes.remaining();
        Arrays.fill(bytes.array(), (byte) 0);
        if (length > LONGEST_BYTES) {
            throw new UsageError("The password is too long: it can be at most " + LONGEST_BYTES
                    + " bytes (a letter such as é counts as two or more).");
        }
        return PasswordEncoderFactories.createDelegatingPasswordEncoder().encode(raw);
    }

    /**
     * Asks for a new password in the terminal, twice, without showing it. The caller wipes the answer after use.
     *
     * @param console {@link System#console()}, which is null when the input or the output is not a terminal
     */
    static char[] ask(Console console) {
        // Some Java versions return a Console even then, so ask it as well.
        if (console == null || !console.isTerminal()) {
            throw new UsageError("No terminal to ask for a password. Give one with --password.");
        }
        return ask(prompt -> console.readPassword("%s", prompt), message -> console.printf("%s%n", message));
    }

    /**
     * The same without a real terminal, for the tests: {@code readHidden} shows a prompt and returns the line typed,
     * or null at the end of the input.
     */
    static char[] ask(Function<String, char[]> readHidden, Consumer<String> show) {
        for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
            char[] first = readHidden.apply("Password for the admin (at least " + SHORTEST + " characters): ");
            char[] second = first == null ? null : readHidden.apply("The same again: ");
            boolean same = second != null && Arrays.equals(first, second);
            wipe(second);
            if (same) {
                return first;
            }
            wipe(first);
            if (second == null) {
                throw new UsageError("No password was typed, so no site was created.");
            }
            if (attempt < ATTEMPTS) {
                show.accept("The two were not the same. Try again.");
            }
        }
        throw new UsageError("The two passwords were not the same, " + ATTEMPTS + " times. No site was created.");
    }

    static void wipe(char[] password) {
        if (password != null) {
            Arrays.fill(password, '\0');
        }
    }
}
