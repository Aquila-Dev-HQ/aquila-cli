package dev.aquilacms.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.IOException;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * {@code aquila run} with real sites. The tool runs as a process of its own, because stopping it from outside is part
 * of what is tested. The first run on a machine needs the network: the Maven Wrapper downloads Maven.
 */
class RunCommandIT {

    @TempDir
    static Path temp;

    /** In a folder with a space in its name. */
    private static Path shop;
    private static int port;

    @BeforeAll
    static void makeASite() throws Exception {
        port = RunningSite.testPort();
        shop = newSite("shop");
    }

    @Test
    void runSaysWhereTheSiteIs() throws Exception {
        try (Tool tool = Tool.start(shop, "run", "--port", "" + port)) {
            tool.waitUntilRunning();

            assertThat(tool.output()).containsOnlyOnce(String.join(System.lineSeparator(),
                    "shop is running",
                    "  site:   http://localhost:" + port + "/",
                    "  admin:  http://localhost:" + port + "/cms/admin/",
                    "Press Ctrl-C to stop."));
            assertThat(RunningSite.at(port).get("/cms/admin/").statusCode()).isEqualTo(200);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"INT", "TERM"})
    void stoppingTheToolStopsTheSite(String signal) throws Exception {
        try (Tool tool = Tool.start(shop, "run", "--port", "" + port)) {
            tool.waitUntilRunning();
            List<ProcessHandle> started = tool.process.descendants().toList();
            assertThat(started).as("Maven and the site").hasSizeGreaterThanOrEqualTo(2);

            // To the tool alone. Ctrl-C in a terminal reaches Maven and the site directly as well.
            tool.signal(signal);

            assertThat(tool.process.waitFor(30, TimeUnit.SECONDS)).as("the tool has ended").isTrue();
            assertThat(tool.process.exitValue()).as(tool.output()).isZero();
            assertThat(started).noneMatch(ProcessHandle::isAlive);
            assertThat(Ports.isFree(port)).isTrue();
        }
    }

    /** Maven is killed and cannot take the site with it: the tool still must. */
    @Test
    void theSiteDoesNotOutliveMaven() throws Exception {
        try (Tool tool = Tool.start(shop, "run", "--port", "" + port)) {
            tool.waitUntilRunning();
            List<ProcessHandle> started = tool.process.descendants().toList();

            tool.process.children().forEach(ProcessHandle::destroyForcibly);

            assertThat(tool.process.waitFor(30, TimeUnit.SECONDS)).as("the tool has ended").isTrue();
            assertThat(tool.process.exitValue()).as(tool.output()).isNotZero();
            assertThat(started).noneMatch(ProcessHandle::isAlive);
            assertThat(Ports.isFree(port)).isTrue();
        }
    }

    /** Also without --port: the port is the one in the site's application.yml. */
    @Test
    void runWorksFromASubfolder() throws Exception {
        Path corner = newSite("corner");
        Files.writeString(corner.resolve("src/main/resources/application.yml"),
                "\nserver:\n  port: " + port + " # not 8080\n", StandardOpenOption.APPEND);

        try (Tool tool = Tool.start(corner.resolve("src/main/java"), "run")) {
            tool.waitUntilRunning();

            assertThat(tool.output()).contains("corner is running", "http://localhost:" + port + "/cms/admin/");
        }
    }

    @Test
    void aBusyPortIsRefusedBeforeMavenStarts() throws Exception {
        try (ServerSocket taken = new ServerSocket(0)) {
            int busy = taken.getLocalPort();
            long start = System.nanoTime();

            Finished refused = Finished.jar(shop, "run", "--port", "" + busy);

            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(5));
            assertThat(refused.exitCode()).isEqualTo(2);
            // The whole output: no line of Maven or Spring.
            assertThat(refused.output().strip())
                    .matches("Port " + busy + " is in use\\. Try: aquila run --port \\d+");
        }
    }

    @Test
    void notInASiteSaysSo() throws Exception {
        Finished refused = Finished.jar(Files.createDirectory(temp.resolve("empty")), "run");

        assertThat(refused.exitCode()).isEqualTo(2);
        assertThat(refused.output().strip())
                .isEqualTo("This is not an Aquila site. Make one with: aquila new <name>");
    }

    @Test
    void aMissingPackageGetsAdvice() throws Exception {
        Path site = newSite("missing", "--aquila-version", "0.0.0-none");
        // Maven notes there that it did not find the version, and words its error differently the next time.
        forgetTheMissingVersion();
        try {
            Finished failed = Finished.run(site, 5, Finished.jarCommand("run", "--port", "" + port));

            assertThat(failed.exitCode()).as(failed.output()).isNotZero();
            assertThat(failed.output()).contains("Non-resolvable parent POM");
            assertThat(failed.output().lines().toList().getLast()).isEqualTo("Maven could not get the Aquila "
                    + "packages. Check the network and the Aquila versions in pom.xml, then try: ./mvnw -U compile");
        } finally {
            forgetTheMissingVersion();
        }
    }

    /** Deletes the folder of the version that does not exist, and nothing else, from the real ~/.m2. */
    private static void forgetTheMissingVersion() throws IOException {
        Path version = Path.of(System.getProperty("user.home"),
                ".m2/repository/dev/aquila-cms/aquila-cms-parent/0.0.0-none");
        if (!Files.exists(version)) {
            return;
        }
        try (Stream<Path> files = Files.list(version)) {
            for (Path file : files.toList()) {
                Files.delete(file);
            }
        }
        Files.delete(version);
    }

    @Test
    void aSiteThatCannotStartIsAFailure() throws Exception {
        Path site = newSite("broken");
        Files.writeString(site.resolve("src/main/resources/db/migration/V1__broken.sql"), "create tabel oops;\n");

        Finished failed = Finished.run(site, 5, Finished.jarCommand("run", "--port", "" + port));

        assertThat(failed.exitCode()).as(failed.output()).isNotZero();
        assertThat(failed.output()).contains("V1__broken.sql")
                .doesNotContain("is running", "could not get the Aquila packages");
        assertThat(failed.output().lines().toList().getLast()).startsWith("broken did not start.");
        assertThat(Ports.isFree(port)).isTrue();
    }

    /** The thread that stops the site must not turn a fault of the tool into a success. */
    @Test
    void aWrapperThatCannotBeStartedIsAFailure() throws Exception {
        Path site = newSite("no-shell");
        Files.writeString(site.resolve("mvnw"), "#!/no/such/shell\n");

        Finished failed = Finished.jar(site, "run", "--port", "" + port);

        assertThat(failed.exitCode()).as(failed.output()).isEqualTo(1);
        assertThat(failed.output()).startsWith("aquila: ").hasLineCount(1);
    }

    @Test
    void helpListsRun() throws Exception {
        assertThat(Finished.jar(temp, "help").output()).containsPattern("(?m)^\\s+run\\s+\\S");
    }

    private static Path newSite(String name, String... options) throws Exception {
        Path folder = Files.createDirectories(temp.resolve("my sites"));
        List<String> command = new ArrayList<>(
                Finished.jarCommand("new", name, "--password", "correct horse"));
        command.addAll(List.of(options));
        Finished created = Finished.run(folder, 1, command);
        assertThat(created.exitCode()).as(created.output()).isZero();
        return folder.resolve(name);
    }

    /** The tool while it runs. Closing it kills whatever is left of it, also after a test that failed. */
    private record Tool(Process process, Path log, ProcessTree tree) implements AutoCloseable {

        static Tool start(Path folder, String... args) throws IOException {
            assertThat(Ports.isFree(port)).as("port " + port + " is free").isTrue();
            Path log = Files.createTempFile(temp, "tool", ".log");
            ProcessBuilder builder = new ProcessBuilder(Finished.jarCommand(args))
                    .directory(folder.toFile())
                    .redirectErrorStream(true)
                    .redirectInput(new File("/dev/null"))
                    .redirectOutput(log.toFile());
            // The Maven Wrapper refuses to start with this, unless the tool gives it the Java it runs on itself.
            builder.environment().put("JAVA_HOME", temp.resolve("no-such-jdk").toString());
            Process process = builder.start();
            return new Tool(process, log, new ProcessTree(process));
        }

        void waitUntilRunning() throws Exception {
            long end = System.nanoTime() + Duration.ofSeconds(180).toNanos();
            while (!output().contains("Press Ctrl-C to stop.")) {
                if (!process.isAlive() || System.nanoTime() > end) {
                    throw new AssertionError("The tool did not say that the site runs:\n" + output());
                }
                Thread.sleep(200);
            }
            tree.look();
        }

        void signal(String name) throws Exception {
            assertThat(new ProcessBuilder("kill", "-" + name, "" + process.pid()).start().waitFor()).isZero();
        }

        String output() throws IOException {
            return Files.readString(log, StandardCharsets.UTF_8);
        }

        @Override
        public void close() {
            tree.stop();
        }
    }
}
