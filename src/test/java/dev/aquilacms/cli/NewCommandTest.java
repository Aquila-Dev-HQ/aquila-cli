package dev.aquilacms.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.yaml.snakeyaml.Yaml;

class NewCommandTest {

    private static final String PASSWORD = "correct-horse";

    @TempDir
    Path folder;

    private final StringWriter out = new StringWriter();
    private final StringWriter err = new StringWriter();

    private int run(String... args) {
        out.getBuffer().setLength(0);
        err.getBuffer().setLength(0);
        return AquilaCli.run(folder, args, new PrintWriter(out), new PrintWriter(err));
    }

    /** A user's mistake: exit code 2, one line on the error output, and nothing in the folder. */
    private void assertRefused(int exitCode) {
        assertThat(exitCode).isEqualTo(2);
        assertThat(err.toString().strip()).isNotEmpty().hasLineCount(1);
        assertThat(out.toString()).isEmpty();
        assertThat(folder).isEmptyDirectory();
    }

    @Test
    void createsTheSiteAndSaysWhatToDoNext() {
        assertThat(run("new", "my-site", "--password", PASSWORD)).isZero();

        assertThat(out.toString().replace("\r\n", "\n")).isEqualTo("""
                Created my-site (Aquila CMS 0.1.0)

                  cd my-site
                  aquila run

                Log in to the admin as admin.
                """);
        assertThat(err.toString()).isEmpty();
        assertThat(folder.resolve("my-site/pom.xml")).exists();
        assertThat(folder.resolve("my-site/src/main/java/com/example/mysite/Application.java")).exists();
        assertThat(folder.resolve("my-site/src/main/resources/static/index.html")).content().contains("My Site");
    }

    @Test
    void aBadNameChangesNothing() {
        for (String name : List.of("My Site", "../shop", "shop-", "", "int")) {
            assertRefused(run("new", name, "--password", PASSWORD));
        }
    }

    @Test
    void anUnknownModuleListsTheKnownOnes() {
        assertRefused(run("new", "shop", "--with", "page", "--with", "shop", "--password", PASSWORD));

        assertThat(err.toString()).contains("\"shop\"").contains("page");
    }

    @Test
    void aModuleGivenTwiceIsAddedOnce() {
        assertThat(run("new", "shop", "--with", "page", "--with", "page", "--password", PASSWORD)).isZero();

        assertThat(folder.resolve("shop/pom.xml")).content()
                .containsOnlyOnce("<artifactId>aquila-page</artifactId>");
    }

    @Test
    void aShortPasswordIsRefused() {
        assertRefused(run("new", "shop", "--password", "abc1234"));

        assertThat(err.toString()).contains("8 characters").doesNotContain("abc1234");
    }

    /** Tests have no terminal, whether Maven or an editor runs them. */
    @Test
    void noTerminalAndNoPasswordIsRefused() {
        assertRefused(run("new", "shop"));

        assertThat(err.toString()).contains("--password");
    }

    @Test
    void packageOptionIsUsedAndChecked() {
        assertRefused(run("new", "shop", "--package", "shop", "--password", PASSWORD));

        // "int" is a fine site name when the package does not come from it.
        assertThat(run("new", "int", "--package", "com.acme.shop", "--password", PASSWORD)).isZero();
        assertThat(folder.resolve("int/src/main/java/com/acme/shop/Application.java")).content()
                .startsWith("package com.acme.shop;");
    }

    @Test
    void adminUserAndAquilaVersionAreWritten() {
        assertThat(run("new", "shop", "--admin-user", "zoë", "--aquila-version", "9.8.7-rc.1",
                "--password", PASSWORD)).isZero();

        assertThat(folder.resolve("shop/src/main/resources/application.yml")).content()
                .contains("username: \"zoë\"");
        assertThat(folder.resolve("shop/pom.xml")).content()
                .contains("<aquila.version>9.8.7-rc.1</aquila.version>");
        assertThat(out.toString()).contains("(Aquila CMS 9.8.7-rc.1)").contains("as zoë");
    }

    @Test
    void anEmptyAdminUserOrAnImpossibleVersionIsRefused() {
        assertRefused(run("new", "shop", "--admin-user", " ", "--password", PASSWORD));
        assertRefused(run("new", "shop", "--admin-user", "a\nb", "--password", PASSWORD));
        assertRefused(run("new", "shop", "--aquila-version", "1 0", "--password", PASSWORD));
        assertRefused(run("new", "shop", "--aquila-version", "", "--password", PASSWORD));
    }

    @Test
    void aFolderWithFilesIsRefusedBeforeAPasswordIsAskedFor() throws IOException {
        Files.createDirectory(folder.resolve("shop"));
        Files.writeString(folder.resolve("shop/notes.txt"), "mine");

        assertThat(run("new", "shop")).isEqualTo(2);

        assertThat(err.toString()).contains("not empty").doesNotContain("--password");
        assertThat(folder.resolve("shop/notes.txt")).hasContent("mine");
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "a folder cannot be closed to writing this way there")
    void aFolderThatCannotBeWrittenToIsAUsersMistake() {
        assertThat(folder.toFile().setWritable(false)).isTrue();
        try {
            assumeFalse(Files.isWritable(folder), "the user running the tests may write anywhere");
            assertRefused(run("new", "shop", "--password", PASSWORD));
            assertThat(err.toString()).contains(folder.resolve("shop").toString()).contains("permission");
        } finally {
            folder.toFile().setWritable(true);
        }
    }

    @Test
    void thePasswordItselfIsNeverWritten() throws IOException {
        assertThat(run("new", "shop", "--with", "page", "--password", PASSWORD)).isZero();

        assertThat(out.toString() + err).doesNotContain(PASSWORD).doesNotContain("{bcrypt}");
        try (Stream<Path> files = Files.walk(folder)) {
            assertThat(files.filter(Files::isRegularFile))
                    .isNotEmpty()
                    .allSatisfy(file -> assertThat(file).content().doesNotContain(PASSWORD));
        }
    }

    /** picocli's own messages repeat what it did not understand, which here is, or may be, a password. */
    @Test
    void aMistypedCommandLineDoesNotShowThePassword() {
        for (String[] args : new String[][] {
                {"new", "shop", "--password", "correct", "horse", "battery"},
                {"new", "shop", "--password=correct", "horse", "--debug"},
                {"new", "shop", "--pasword", "horse"},
                {"new", "shop", "--pasword=horse"},
                {"new", "shop", "-p", "horse"},
                {"new", "shop", "--admin-password=horse"},
                {"new", "shop", "password", "horse"},
        }) {
            assertThat(run(args)).isEqualTo(2);
            assertThat(err.toString()).contains("quotes").doesNotContain("horse", "battery");
            assertThat(folder).isEmptyDirectory();
        }
        // These went wrong in another way: an option's value is missing, or looks like an option.
        for (String[] args : new String[][] {
                {"new", "shop", "--password", "-horse"},
                {"new", "shop", "--password", "--horse", "--debug"},
                {"new", "shop", "--password", "--package=horse"},
                {"new", "shop", "--aquila-version", "--password=horsebattery"},
                {"new", "shop", "--admin-user=--password=horsebattery"},
                {"new", "shop", "--package=--password=horsebattery"},
                {"new", "shop", "--password=correct\nhorse", "battery"},
                {"new", "shop", "--password=horsebattery", "--password=horsebattery"},
                {"new", "shop", "--password", "horsebattery", "--password=horsebattery"},
                {"new", "shop", "--password=horsebattery", "--password", "horsebattery"},
                {"new", "--password", "horsebattery"},
                {"new", "shop", "--password"},
        }) {
            assertRefused(run(args));
            assertThat(err.toString()).as(String.join(" ", args)).doesNotContain("horse", "battery");
        }
    }

    /** Here "new" was not understood, so picocli reports the whole line as unknown. */
    @Test
    void aMistypedLineOutsideNewDoesNotShowThePasswordEither() {
        for (String[] args : new String[][] {
                {"nwe", "shop", "--password", "horse"},
                {"nwe", "shop", "--admin-password=horse"},
                {"--password=horse", "new", "shop"},
                {"--password", "horse", "new", "shop"},
                {"-phorse", "new", "shop"},
        }) {
            assertThat(run(args)).as(String.join(" ", args)).isEqualTo(2);
            assertThat(err.toString()).as(String.join(" ", args)).isNotBlank().doesNotContain("horse");
            assertThat(folder).isEmptyDirectory();
        }
        // It still says which command it does not know.
        run("nwe", "shop", "--password", "horse");
        assertThat(err.toString()).contains("nwe").contains("aquila help");
    }

    @Test
    void theMessageSaysWhatToDoAboutAPasswordThatLooksLikeAnOption() {
        assertRefused(run("new", "shop", "--password", "-hunter2222"));
        assertThat(err.toString()).contains("--password=").doesNotContain("hunter");

        assertRefused(run("new", "--password", PASSWORD));
        assertThat(err.toString()).contains("<name>");

        assertRefused(run("new", "shop", "--aquila-version", "--password=" + PASSWORD));
        assertThat(err.toString()).contains("--aquila-version");
    }

    /** picocli gives some first characters a meaning of its own; in a password they have none. */
    @Test
    void aPasswordIsTakenExactlyAsTyped() throws IOException {
        Files.writeString(folder.resolve("horsebattery"), "from-the-file");
        List<String[]> commandLines = List.of(
                new String[] {"@@horsebattery", "--password", "@@horsebattery"},
                new String[] {"@horsebattery", "--password", "@horsebattery"},
                new String[] {"@@horsebattery", "--password=@@horsebattery"},
                new String[] {"-hunter2222", "--password=-hunter2222"},
                new String[] {"--package=x", "--password=--package=x"},
                new String[] {"--debug --help", "--password=--debug --help"},
                new String[] {"\"quoted=pw\"", "--password=\"quoted=pw\""});
        for (int i = 0; i < commandLines.size(); i++) {
            String[] line = commandLines.get(i);
            List<String> args = new ArrayList<>(List.of("new", "site" + i));
            args.addAll(List.of(line).subList(1, line.length));
            args.addAll(List.of("--admin-user", "zoe"));

            assertThat(run(args.toArray(String[]::new))).as(line[0] + ": " + err).isZero();

            assertThat(PasswordEncoderFactories.createDelegatingPasswordEncoder().matches(line[0], hashIn("site" + i)))
                    .as(line[0]).isTrue();
            assertThat(folder.resolve("site" + i + "/src/main/resources/application.yml")).content()
                    .contains("username: \"zoe\"");
        }
    }

    private String hashIn(String site) throws IOException {
        Map<String, Map<String, Map<String, Map<String, String>>>> settings = new Yaml().load(
                Files.readString(folder.resolve(site + "/src/main/resources/application.yml")));
        return settings.get("aquila").get("cms").get("admin").get("password-hash");
    }

    @Test
    void anAtFileIsNotExpanded() throws IOException {
        Path file = Files.writeString(folder.resolve("args"), "--password horse battery");

        assertThat(run("new", "shop", "@" + file)).isEqualTo(2);

        assertThat(err.toString()).doesNotContain("horse", "battery");
        assertThat(folder.resolve("shop")).doesNotExist();
    }

    @Test
    void helpListsNew() {
        assertThat(run("help")).isZero();
        assertThat(out.toString()).contains("new").contains("Create a site");

        assertThat(run("help", "new")).isZero();
        assertThat(out.toString()).contains("--package", "--with", "--admin-user", "--password", "--aquila-version",
                "Known: page.");
    }
}
