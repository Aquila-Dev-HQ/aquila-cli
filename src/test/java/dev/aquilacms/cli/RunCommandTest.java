package dev.aquilacms.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.assertj.core.api.AbstractStringAssert;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/** The mistakes that {@code aquila run} refuses before it starts anything. RunCommandIT runs real sites. */
class RunCommandTest {

    private final StringWriter out = new StringWriter();
    private final StringWriter err = new StringWriter();

    @TempDir
    Path temp;

    private Path site;

    @BeforeEach
    void writeASite() {
        site = temp.resolve("shop");
        SiteWriter.write(new SiteSpec("shop", "Shop", "com.acme.shop", site, List.of(), "admin",
                "{bcrypt}$2a$10$abcdefghijklmnopqrstuv", "9.8.7"));
    }

    @Test
    void aPortThatDoesNotExistIsRefused() {
        for (String port : List.of("0", "65536")) {
            assertRefused(site, "--port", port).contains("--port").contains("65535");
        }
    }

    @Test
    void aSiteWithoutItsWrapperIsRefused() throws IOException {
        // The one the tool would start: on Windows that is the batch file beside the shell script.
        String wrapper = System.getProperty("os.name").startsWith("Windows") ? "mvnw.cmd" : "mvnw";
        Files.delete(site.resolve(wrapper));

        assertRefused(site).contains(site.toString()).contains("no " + wrapper).contains("aquila new <name>");
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "files are not marked as programs there")
    void aWrapperThatMayNotRunIsRefused() {
        assertThat(site.resolve("mvnw").toFile().setExecutable(false, false)).isTrue();

        assertRefused(site).contains("chmod +x").contains("mvnw");
    }

    /** A likely slip. The message must not send the user to the options of "new". */
    @Test
    void anUnknownOptionPointsAtTheHelpOfRun() {
        assertThat(refused(site, "-p", "8082"))
                .contains("'-p'", "'aquila help run'").doesNotContain("help new", "password");
    }

    private AbstractStringAssert<?> assertRefused(Path folder, String... options) {
        return assertThat(refused(folder, options)).hasLineCount(1);
    }

    /** Checks that this is a user's mistake and returns what the tool says about it. */
    private String refused(Path folder, String... options) {
        err.getBuffer().setLength(0);
        String[] args = new String[options.length + 1];
        args[0] = "run";
        System.arraycopy(options, 0, args, 1, options.length);

        assertThat(AquilaCli.run(folder, args, new PrintWriter(out), new PrintWriter(err))).isEqualTo(2);

        assertThat(out.toString()).isEmpty();
        return err.toString();
    }
}
