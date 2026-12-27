package dev.aquilacms.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * Runs install.sh against a small web server on this machine that stands in for GitHub. Every run has a home folder of
 * its own inside the test's temp folder; {@link #start} refuses to run the script with any other.
 */
class InstallScriptIT {

    private static final Path SCRIPT = Path.of("install.sh").toAbsolutePath();
    private static final String ZIP = "aquila-cli.zip";
    private static final String SUM = "aquila-cli.zip.sha256";

    /** Every program install.sh and the launcher may use, except java. */
    private static final List<String> PROGRAMS = List.of("sh", "cat", "chmod", "curl", "dirname", "grep", "id", "ln",
            "ls", "mkdir", "mktemp", "mv", "readlink", "rm", "rmdir", "sed", "sha256sum", "tr", "unzip");

    @TempDir
    Path temp;

    private Path home;
    private Path scratch;
    private Path tool;
    private Path link;
    private HttpServer server;
    private final Map<String, String> env = new HashMap<>();
    private final Map<String, byte[]> files = new HashMap<>();
    private final List<String> requests = new CopyOnWriteArrayList<>();
    private volatile int errorStatus = 404;

    @BeforeEach
    void setUp() throws Exception {
        home = Files.createDirectory(temp.resolve("home folder")); // with a space, as some homes have
        scratch = Files.createDirectory(temp.resolve("scratch"));
        tool = home.resolve(".aquila/cli/aquila");
        link = home.resolve(".local/bin/aquila");

        files.put(ZIP, Files.readAllBytes(Path.of("target", ZIP)));
        files.put(SUM, Files.readAllBytes(Path.of("target", SUM)));
        server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        server.createContext("/", this::answer);
        server.start();

        env.put("HOME", home.toString());
        env.put("TMPDIR", scratch.toString());
        env.put("PATH", System.getenv("PATH"));
        env.put("JAVA_HOME", System.getProperty("java.home"));
        env.put("AQUILA_DOWNLOAD_BASE", "http://127.0.0.1:" + server.getAddress().getPort() + "/releases");
    }

    @AfterEach
    void tearDown() throws IOException {
        if (server != null) {
            server.stop(0);
        }
        // JUnit warns about every link out of the temp folder that it has to delete itself.
        Path programs = temp.resolve("programs");
        if (Files.isDirectory(programs)) {
            for (String program : names(programs)) {
                Files.delete(programs.resolve(program));
            }
        }
    }

    @Test
    void installsAndTheToolStarts() throws Exception {
        Result result = install();

        assertInstalled(result);
        assertThat(requests).contains("/releases/latest/download/" + ZIP, "/releases/latest/download/" + SUM);
        assertThat(names(tool.getParent())).containsExactlyInAnyOrder(
                "aquila", "aquila.bat", "aquila-cli.jar", "LICENSE");
        assertThat(scratch).isEmptyDirectory();
    }

    @Test
    void worksWhenPipedIntoSh() throws Exception {
        assertInstalled(finish(start(SCRIPT, "sh")));
    }

    @Test
    void worksWhenPipedIntoBash() throws Exception {
        assumeTrue(onPath("bash"), "bash is not installed");
        assertInstalled(finish(start(SCRIPT, "bash")));
    }

    @Test
    void aScriptCutOffHalfWayDoesNothing() throws Exception {
        String script = Files.readString(SCRIPT);
        int lastLine = script.stripTrailing().lastIndexOf('\n') + 1;
        assertThat(script.substring(lastLine)).startsWith("main");
        List<Integer> cuts = new ArrayList<>(List.of(lastLine, lastLine + 1, lastLine + 3));
        for (int cut = 0; cut < lastLine; cut += 97) {
            cuts.add(cut);
        }
        for (int cut : cuts) {
            Path part = Files.writeString(temp.resolve("part.sh"), script.substring(0, cut));
            finish(start(part, "sh"));
            assertThat(home).as("cut after %d characters", cut).isEmptyDirectory();
        }
        assertThat(requests).isEmpty();
        assertThat(scratch).isEmptyDirectory();
    }

    @Test
    void aGivenVersionIsTheOneDownloaded() throws Exception {
        env.put("AQUILA_VERSION", "0.1.0");

        assertInstalled(install());
        assertThat(requests).contains("/releases/download/v0.1.0/" + ZIP, "/releases/download/v0.1.0/" + SUM);
    }

    @Test
    void theFoldersCanBeChosen() throws Exception {
        tool = temp.resolve("chosen/tool/aquila");
        link = temp.resolve("chosen/bin/aquila");
        env.put("AQUILA_HOME", tool.getParent().toString());
        env.put("AQUILA_BIN", link.getParent().toString());

        assertInstalled(install());
        assertThat(home).isEmptyDirectory();
    }

    @Test
    void aSecondRunUpgradesInPlace() throws Exception {
        assertInstalled(install());
        Path jar = tool.resolveSibling("aquila-cli.jar");
        Files.writeString(jar, "an older version");

        assertInstalled(install());
        assertThat(jar).hasSameBinaryContentAs(Path.of("target", "aquila-cli.jar"));
        assertThat(names(tool.getParent())).hasSize(4);
        assertThat(names(home.resolve(".aquila"))).containsExactly("cli");
    }

    @Test
    void anInterruptedUpgradeLeavesTheOldToolWorking() throws Exception {
        assertInstalled(install());
        CountDownLatch asked = new CountDownLatch(1);
        CountDownLatch goOn = new CountDownLatch(1);
        server.createContext("/files/" + ZIP, exchange -> {
            exchange.sendResponseHeaders(200, 1000);
            exchange.getResponseBody().write(new byte[10]);
            exchange.getResponseBody().flush();
            asked.countDown();
            try {
                goOn.await(30, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            exchange.close();
        });

        Process upgrade = start(null, "sh", SCRIPT.toString());
        assertThat(asked.await(30, TimeUnit.SECONDS)).isTrue();
        upgrade.destroy(); // SIGTERM; the shell acts on it once its download has ended
        goOn.countDown();

        assertThat(finish(upgrade).exitCode()).isEqualTo(143);
        assertToolStarts();
        assertThat(names(tool.getParent())).hasSize(4);
        assertThat(scratch).isEmptyDirectory();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "0000000000000000000000000000000000000000000000000000000000000000  aquila-cli.zip\n",
            "",
            "<!DOCTYPE html>\n<html><body>Access denied</body></html>\n",
            "aquila-cli.zip\n"})
    void aWrongChecksumInstallsNothing(String sum) throws Exception {
        files.put(SUM, sum.getBytes(StandardCharsets.UTF_8));

        assertRefused(install(), "checksum");
    }

    @Test
    void aChecksumOfAnotherFileInstallsNothing() throws Exception {
        String sum = new String(files.get(SUM), StandardCharsets.UTF_8);
        files.put(SUM, sum.replace(ZIP, "other.zip").getBytes(StandardCharsets.UTF_8));

        assertRefused(install(), "checksum");
    }

    @Test
    void aFailedUpgradeLeavesTheOldToolWorking() throws Exception {
        assertInstalled(install());
        files.put(ZIP, "something else".getBytes(StandardCharsets.UTF_8));

        Result result = install();

        assertThat(result.exitCode()).isNotZero();
        assertThat(result.err()).contains("checksum");
        assertToolStarts();
    }

    @ParameterizedTest
    @ValueSource(ints = {404, 500})
    void aMissingDownloadInstallsNothing(int status) throws Exception {
        files.clear();
        errorStatus = status;

        assertRefused(install(), "download", ZIP);
    }

    @Test
    void aDownloadThatStopsHalfWayInstallsNothing() throws Exception {
        server.createContext("/files/" + ZIP, exchange -> {
            byte[] zip = files.get(ZIP);
            exchange.sendResponseHeaders(200, zip.length);
            exchange.getResponseBody().write(zip, 0, zip.length / 2);
            exchange.close();
        });

        assertRefused(install(), "download");
    }

    @Test
    void anotherFileAtTheLinkIsLeftAlone() throws Exception {
        Files.createDirectories(link.getParent());
        Files.writeString(link, "mine");

        Result result = install();

        assertThat(result.exitCode()).as(result.toString()).isZero();
        assertThat(link).hasContent("mine");
        assertThat(result.out()).contains(tool.toString()).contains("link " + link + " was not made");
        assertToolStarts();
    }

    @Test
    void aLinkToAnotherProgramIsLeftAlone() throws Exception {
        Files.createDirectories(link.getParent());
        Path other = Files.writeString(temp.resolve("other"), "another program");
        Files.createSymbolicLink(link, other);

        Result result = install();

        assertThat(result.exitCode()).as(result.toString()).isZero();
        assertThat(Files.readSymbolicLink(link)).isEqualTo(other);
        assertThat(result.out()).contains("link " + link + " was not made");
    }

    @Test
    void aFolderWithOtherFilesIsNotInstalledInto() throws Exception {
        Path mine = Files.writeString(home.resolve("LICENSE"), "mine");
        env.put("AQUILA_HOME", home.toString());

        Result result = install();

        assertThat(result.exitCode()).isNotZero();
        assertThat(result.err()).hasLineCount(1).contains("AQUILA_HOME");
        assertThat(names(home)).containsExactly("LICENSE");
        assertThat(mine).hasContent("mine");
    }

    @Test
    void saysWhenTheBinFolderIsNotOnThePath() throws Exception {
        assertThat(install().out()).contains(link.getParent() + " is not on your PATH");

        env.put("PATH", link.getParent() + ":" + env.get("PATH"));
        assertThat(install().out()).doesNotContain("PATH");
    }

    @ParameterizedTest
    @ValueSource(strings = {"openjdk version \\\"21.0.2\\\" 2024-01-16", "java version \\\"1.8.0_392\\\"", "no idea"})
    void anOldJavaIsToldWhatToDo(String version) throws Exception {
        Path java = fakeJava(version);

        assertRefused(install(), "Java 25", java.toString());
        assertThat(requests).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"openjdk version \\\"25-ea\\\" 2025-09-16", "java version \\\"26.0.1\\\" 2026-04-21 LTS"})
    void aNewJavaOnThePathIsAccepted(String version) throws Exception {
        fakeJava(version);

        assertInstalled(install());
    }

    @Test
    void noJavaIsToldWhatToDo() throws Exception {
        env.remove("JAVA_HOME");
        env.put("PATH", folderOf(PROGRAMS).toString());

        assertRefused(install(), "JDK 25", "JAVA_HOME", "PATH");
        assertThat(requests).isEmpty();
    }

    @Test
    void aWrongJavaHomeIsToldWhatToDo() throws Exception {
        env.put("JAVA_HOME", temp.resolve("nowhere").toString());

        assertRefused(install(), "JDK 25", "JAVA_HOME is " + temp.resolve("nowhere"));
        assertThat(requests).isEmpty();
    }

    @Test
    void worksWithWgetShasumAndJarInstead() throws Exception {
        assumeTrue(onPath("wget") && onPath("shasum"), "wget or shasum is not installed");
        List<String> programs = new ArrayList<>(PROGRAMS);
        programs.removeAll(List.of("curl", "sha256sum", "unzip"));
        programs.addAll(List.of("wget", "shasum"));
        env.put("PATH", folderOf(programs).toString());

        assertInstalled(install());
    }

    @ParameterizedTest
    @ValueSource(strings = {"curl", "sha256sum"})
    void aMissingProgramIsNamed(String program) throws Exception {
        List<String> programs = new ArrayList<>(PROGRAMS);
        programs.remove(program);
        env.put("PATH", folderOf(programs).toString());

        assertRefused(install(), program);
        assertThat(requests).isEmpty();
    }

    @Test
    void rootMustChooseTheFolder() throws Exception {
        Path bin = Files.createDirectory(temp.resolve("root"));
        script(bin.resolve("id"), "echo 0");
        env.put("PATH", bin + ":" + env.get("PATH"));

        assertRefused(install(), "root", "AQUILA_HOME");

        env.put("AQUILA_HOME", tool.getParent().toString());
        assertInstalled(install());
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://example.invalid/releases", "http://localhost.example.invalid/releases",
            "http://127.0.0.1:80@example.invalid/releases", "ftp://example.invalid/releases"})
    void anAddressThatIsNotHttpsIsRefused(String base) throws Exception {
        env.put("AQUILA_DOWNLOAD_BASE", base);

        assertRefused(install(), "https");
    }

    @Test
    void withoutAHomeNothingIsGuessed() throws Exception {
        env.put("AQUILA_HOME", ""); // empty counts as not set
        ProcessBuilder builder = new ProcessBuilder("sh", "-c", "unset HOME; exec sh \"$0\"", SCRIPT.toString());

        assertRefused(finish(start(builder)), "HOME");
    }

    // --- running the script

    private record Result(int exitCode, String out, String err) {
    }

    private Result install() throws Exception {
        return finish(start(null, "sh", SCRIPT.toString()));
    }

    /** Starts a command, with a file as its standard input or, for null, with none. */
    private Process start(Path input, String... command) throws IOException {
        ProcessBuilder builder = new ProcessBuilder(command);
        if (input != null) {
            // Through cat, so that the shell reads a real pipe, as it does after curl.
            builder.command("sh", "-c", "cat \"$1\" | \"$0\"", command[0], input.toString());
        }
        return start(builder);
    }

    private Process start(ProcessBuilder builder) throws IOException {
        builder.environment().clear();
        builder.environment().putAll(env);
        String used = builder.environment().get("HOME");
        if (used == null || !Path.of(used).startsWith(temp) || Path.of(used).equals(Path.of(realHome()))) {
            throw new AssertionError("install.sh must not run with the home " + used);
        }
        if (builder.environment().get("AQUILA_DOWNLOAD_BASE") == null) {
            throw new AssertionError("install.sh must not run against the real address");
        }
        return builder.directory(temp.toFile())
                .redirectInput(Path.of("/dev/null").toFile())
                .redirectOutput(temp.resolve("out.txt").toFile())
                .redirectError(temp.resolve("err.txt").toFile())
                .start();
    }

    private static String realHome() {
        return System.getProperty("user.home");
    }

    private Result finish(Process process) throws Exception {
        if (!process.waitFor(60, TimeUnit.SECONDS)) {
            new ProcessTree(process).stop();
            throw new AssertionError("install.sh did not end: " + Files.readString(temp.resolve("out.txt")));
        }
        return new Result(process.exitValue(),
                Files.readString(temp.resolve("out.txt")), Files.readString(temp.resolve("err.txt")));
    }

    // --- what is expected

    private void assertInstalled(Result result) throws Exception {
        assertThat(result.exitCode()).as(result.toString()).isZero();
        assertThat(result.err()).isEmpty();
        assertThat(result.out()).contains(tool.getParent().toString());
        assertThat(link).isSymbolicLink();
        assertThat(link.toRealPath()).isEqualTo(tool.toRealPath());
        assertToolStarts();
    }

    private void assertToolStarts() throws Exception {
        ProcessBuilder builder = new ProcessBuilder(tool.toString(), "--version");
        Result version = finish(start(builder));
        assertThat(version.out().strip()).as(version.toString())
                .matches("aquila 0\\.\\S+ \\(creates Aquila CMS 0\\.\\S+ sites\\)");
    }

    /** It failed with one line that has these words, and left nothing behind. */
    private void assertRefused(Result result, String... words) throws IOException {
        assertThat(result.exitCode()).as(result.toString()).isNotZero();
        assertThat(result.err()).hasLineCount(1).contains(words);
        assertThat(home).isEmptyDirectory();
        assertThat(scratch).isEmptyDirectory();
    }

    private static List<String> names(Path folder) throws IOException {
        try (Stream<Path> entries = Files.list(folder)) {
            return entries.map(entry -> entry.getFileName().toString()).toList();
        }
    }

    // --- the machine the script finds

    /** Puts a java first on the PATH that reports this version, and otherwise does what the real one does. */
    private Path fakeJava(String version) throws IOException {
        Path bin = Files.createDirectory(temp.resolve("fake"));
        String real = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        Path java = script(bin.resolve("java"),
                "if [ \"$1\" = -version ]; then echo \"" + version + "\" >&2; else exec \"" + real + "\" \"$@\"; fi");
        env.remove("JAVA_HOME");
        env.put("PATH", bin + ":" + env.get("PATH"));
        return java;
    }

    private static Path script(Path file, String body) throws IOException {
        Files.writeString(file, "#!/bin/sh\n" + body + "\n");
        assertThat(file.toFile().setExecutable(true)).isTrue();
        return file;
    }

    /** A folder with links to these programs and nothing else, to be the whole PATH. */
    private Path folderOf(List<String> programs) throws IOException {
        Path bin = Files.createDirectory(temp.resolve("programs"));
        for (String program : programs) {
            Path found = find(program);
            assertThat(found).as(program).isNotNull();
            Files.createSymbolicLink(bin.resolve(program), found);
        }
        return bin;
    }

    private static boolean onPath(String program) {
        return find(program) != null;
    }

    private static Path find(String program) {
        return Stream.of(System.getenv("PATH").split(":"))
                .map(folder -> Path.of(folder, program))
                .filter(Files::isExecutable)
                .findFirst()
                .orElse(null);
    }

    // --- the server

    /** As GitHub does, a release's address redirects to where the file is. */
    private void answer(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        requests.add(path);
        try (exchange; InputStream ignored = exchange.getRequestBody()) {
            String name = path.substring(path.lastIndexOf('/') + 1);
            byte[] body = files.get(name);
            if (body == null) {
                exchange.sendResponseHeaders(errorStatus, -1);
            } else if (path.startsWith("/releases/")) {
                exchange.getResponseHeaders().add("Location", "/files/" + name);
                exchange.sendResponseHeaders(302, -1);
            } else {
                exchange.sendResponseHeaders(200, body.length == 0 ? -1 : body.length);
                exchange.getResponseBody().write(body);
            }
        }
    }
}
