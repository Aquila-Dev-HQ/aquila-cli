package dev.aquilacms.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/** Which Java starts the tool: the choice in the shell script, and what {@link Launcher} says about an old one. */
@DisabledOnOs(OS.WINDOWS)
class LauncherTest {

    @TempDir
    Path temp;

    @Test
    void theRefusalSaysWhereTheOldJavaCameFrom() throws IOException {
        Path jdk = Files.createDirectories(temp.resolve("jdk-21"));
        Files.createDirectory(jdk.resolve("jre"));
        Path link = Files.createSymbolicLink(temp.resolve("current"), jdk);

        assertThat(Launcher.origin(jdk.toString(), link.toString())).isEqualTo("JAVA_HOME (" + link + ")");
        // Java 8 calls the "jre" folder inside the JDK its home.
        assertThat(Launcher.origin(jdk.resolve("jre").toString(), jdk.toString()))
                .isEqualTo("JAVA_HOME (" + jdk + ")");
        for (String other : new String[] {null, "", temp.toString()}) {
            assertThat(Launcher.origin(jdk.toString(), other)).isEqualTo("the path (" + jdk + ")");
        }

        assertThat(Launcher.javaProblem(21, "JAVA_HOME (/jdk-21)"))
                .contains("25", "Java 21", "from JAVA_HOME (/jdk-21)")
                .hasLineCount(1);
        assertThat(Launcher.javaProblem(25, "the path (/jdk-25)")).isNull();
    }

    @Test
    void theScriptRefusesABrokenJavaHome() throws Exception {
        String missing = temp.resolve("no such jdk").toString();

        Finished refused = script(missing);

        assertThat(refused.exitCode()).isEqualTo(2);
        assertThat(refused.output()).startsWith("aquila: JAVA_HOME").contains(missing).hasLineCount(1);
    }

    @Test
    void theScriptUsesJavaHome() throws Exception {
        Path bin = Files.createDirectories(temp.resolve("my jdk/bin"));
        Files.writeString(bin.resolve("java"), "#!/bin/sh\necho \"fake java: $*\"\n");
        assertThat(bin.resolve("java").toFile().setExecutable(true)).isTrue();

        Finished started = script(bin.getParent().toString());

        assertThat(started.exitCode()).isZero();
        assertThat(started.output()).startsWith("fake java: -jar ").endsWith("aquila-cli.jar --version\n");
    }

    private Finished script(String javaHome) throws IOException, InterruptedException {
        ProcessBuilder builder = new ProcessBuilder(
                Path.of("src/main/dist/aquila").toAbsolutePath().toString(), "--version")
                .redirectErrorStream(true);
        builder.environment().put("JAVA_HOME", javaHome);
        Process process = builder.start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        return new Finished(process.waitFor(), output);
    }
}
