package dev.aquilacms.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Path;
import java.util.concurrent.Callable;

import org.junit.jupiter.api.Test;
import picocli.CommandLine.Command;

class AquilaCliTest {

    private final StringWriter out = new StringWriter();
    private final StringWriter err = new StringWriter();

    private int run(String... args) {
        return AquilaCli.run(args, new PrintWriter(out), new PrintWriter(err));
    }

    /** Runs with the two test-only commands below registered beside the real ones. */
    private int runWithTestCommands(String... args) {
        return AquilaCli.run(Path.of(""), args, new PrintWriter(out), new PrintWriter(err),
                new Mistake(), new Fault());
    }

    @Command(name = "mistake")
    static class Mistake implements Callable<Integer> {
        @Override
        public Integer call() {
            throw new UsageError("The folder shop is not empty.");
        }
    }

    @Command(name = "fault")
    static class Fault implements Callable<Integer> {
        @Override
        public Integer call() {
            throw new IllegalStateException("the disk caught fire");
        }
    }

    @Test
    void versionNamesTheToolAndTheAquilaVersion() {
        assertThat(run("--version")).isZero();

        assertThat(out.toString().strip()).matches("aquila \\S+ \\(creates Aquila CMS \\S+ sites\\)");
        // Both numbers come from files the build writes or copies; an unreplaced ${...} would still match above.
        assertThat(out.toString()).doesNotContain("$").contains("aquila 0.").contains("CMS 0.");
    }

    @Test
    void helpListsTheCommands() {
        assertThat(run("help")).isZero();
        assertThat(out.toString()).contains("aquila").contains("help").contains("run");
    }

    @Test
    void noCommandShowsTheHelp() {
        assertThat(run()).isZero();
        // On some terminals the help is coloured, and the codes for that stand between the words.
        assertThat(out.toString().replaceAll("\\u001B\\[[0-9;]*m", "")).contains("Usage: aquila");
    }

    @Test
    void anUnknownCommandIsAUsersMistake() {
        assertThat(run("frobnicate")).isEqualTo(2);

        assertThat(err.toString()).contains("frobnicate").contains("aquila help");
        assertThat(out.toString() + err).doesNotContain("Exception").doesNotContain("\tat ");
    }

    /** "run" has no password to keep off the screen, so its mistakes are named, also those that begin with a p. */
    @Test
    void anUnknownOptionOfRunIsNamed() {
        assertThat(run("run", "--prt", "8082")).isEqualTo(2);

        assertThat(err.toString()).contains("--prt").contains("aquila help run");
    }

    @Test
    void aUsageErrorPrintsOnlyItsMessage() {
        assertThat(runWithTestCommands("mistake", "--debug")).isEqualTo(2);

        assertThat(err.toString()).isEqualTo("The folder shop is not empty." + System.lineSeparator());
        assertThat(out.toString()).isEmpty();
    }

    @Test
    void aFaultPrintsOneLineAndATraceOnlyWithDebug() {
        assertThat(runWithTestCommands("fault")).isEqualTo(1);
        assertThat(err.toString()).isEqualTo("aquila: the disk caught fire" + System.lineSeparator());

        // --debug is accepted on either side of the command's name.
        for (String[] args : new String[][] {{"--debug", "fault"}, {"fault", "--debug"}}) {
            err.getBuffer().setLength(0);
            assertThat(runWithTestCommands(args)).isEqualTo(1);
            assertThat(err.toString()).startsWith("aquila: the disk caught fire").contains("\tat ");
        }
        assertThat(out.toString()).isEmpty();
    }

    @Test
    void anOldJavaIsRefused() {
        assertThatThrownBy(() -> AquilaCli.checkJava(21))
                .isInstanceOf(UsageError.class)
                .hasMessageContaining("21")
                .hasMessageContaining("25");
        assertThatCode(() -> AquilaCli.checkJava(25)).doesNotThrowAnyException();
        assertThatCode(() -> AquilaCli.checkJava(26)).doesNotThrowAnyException();
    }

    @Test
    void theJavaVersionIsReadFromBothNumberingSchemes() {
        assertThat(Launcher.featureOf("1.8")).isEqualTo(8);
        assertThat(Launcher.featureOf("21")).isEqualTo(21);
        assertThat(Launcher.featureOf("25")).isEqualTo(25);
    }

    @Test
    void anOldJavaCanStillLoadTheClassThatRefusesIt() throws IOException {
        // Class file version 52 is Java 8. See the compiler plugin in pom.xml.
        assertThat(classFileVersion("Launcher.class")).isEqualTo(52);
        assertThat(classFileVersion("AquilaCli.class")).isEqualTo(69);
    }

    private static int classFileVersion(String name) throws IOException {
        try (InputStream in = Launcher.class.getResourceAsStream(name);
                DataInputStream data = new DataInputStream(in)) {
            data.readInt(); // magic number
            data.readUnsignedShort(); // minor version
            return data.readUnsignedShort();
        }
    }
}
