package dev.aquilacms.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathFactory;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Document;
import org.yaml.snakeyaml.Yaml;

class SiteWriterTest {

    private static final String HASH = "{bcrypt}$2a$10$abcdefghijklmnopqrstuv";
    private static final Catalogue.Module PAGE = Catalogue.load().module("page").orElseThrow();

    @TempDir
    Path temp;

    @Test
    void writesEveryFileOfThePlainSite() throws IOException {
        Path site = temp.resolve("shop");

        SiteWriter.write(spec(site));

        assertThat(filesIn(site)).containsExactlyInAnyOrder(
                ".gitignore",
                ".mvn/wrapper/maven-wrapper.properties",
                "README.md",
                "mvnw",
                "mvnw.cmd",
                "pom.xml",
                "src/main/java/com/acme/shop/Application.java",
                "src/main/resources/application.yml",
                "src/main/resources/db/migration/.gitkeep",
                "src/main/resources/static/index.html",
                "src/test/java/com/acme/shop/ApplicationTest.java");
        assertThat(site.resolve("src/main/java/com/acme/shop/Application.java")).content()
                .startsWith("package com.acme.shop;");
        assertThat(site.resolve("src/test/java/com/acme/shop/ApplicationTest.java")).content()
                .startsWith("package com.acme.shop;");
    }

    @Test
    void theSiteHasNoContentTypeOfItsOwn() throws IOException {
        Path site = written(PAGE);

        assertThat(filesIn(site)).noneMatch(file -> file.endsWith(".sql"));
        assertThat(filesIn(site)).filteredOn(file -> file.endsWith(".java"))
                .isNotEmpty()
                .allSatisfy(file -> assertThat(site.resolve(file)).content().doesNotContain("@CmsType"));
    }

    @Test
    void noPlaceholderIsLeftInAnyFile() throws IOException {
        Path plain = temp.resolve("plain");
        SiteWriter.write(spec(plain));

        for (Path site : List.of(plain, written(PAGE))) {
            for (String file : filesIn(site)) {
                assertThat(site.resolve(file)).content().as(file).doesNotContain("{{");
            }
        }
    }

    @Test
    void thePomNamesTheNewCoordinates() throws Exception {
        Path site = written();
        Document pom = xml(site.resolve("pom.xml"));

        assertThat(at(pom, "/project/parent/groupId")).isEqualTo("dev.aquila-cms");
        assertThat(at(pom, "/project/parent/artifactId")).isEqualTo("aquila-cms-parent");
        assertThat(at(pom, "/project/parent/version")).isEqualTo("9.8.7");
        assertThat(at(pom, "/project/groupId")).isEqualTo("com.acme.shop");
        assertThat(at(pom, "/project/artifactId")).isEqualTo("shop");
        assertThat(at(pom, "/project/properties/aquila.version")).isEqualTo("9.8.7");
        assertThat(at(pom, "//dependency[artifactId='aquila-cms']/groupId")).isEqualTo("dev.aquila-cms");
        assertThat(at(pom, "//dependency[artifactId='aquila-cms']/version")).isEqualTo("${aquila.version}");
        assertThat(site.resolve("pom.xml")).content()
                .doesNotContain("aquila-page", "frontend-maven-plugin", "null");
    }

    @Test
    void withPageAddsTheModule() throws Exception {
        Path site = written(PAGE);
        Document pom = xml(site.resolve("pom.xml"));

        assertThat(at(pom, "/project/properties/aquila-page.version")).isEqualTo(PAGE.version());
        assertThat(at(pom, "/project/dependencies/dependency[artifactId='aquila-page']/groupId"))
                .isEqualTo("dev.aquila-cms");
        assertThat(at(pom, "/project/dependencies/dependency[artifactId='aquila-page']/version"))
                .isEqualTo("${aquila-page.version}");
        assertThat(site.resolve("src/main/resources/templates/pages/content.html")).content()
                .contains("<main><aquila:slot name=\"content\"/></main>");
        assertThat(site.resolve("README-pages.md")).exists();
    }

    /**
     * application.yml advises taking the hash out of it in production. The site's own test, and so its build, must
     * then still pass: it brings a hash of its own. (That it really passes takes a build, too slow for here.)
     */
    @Test
    void theSitesTestDoesNotNeedTheHashInApplicationYml() throws IOException {
        Path site = written();
        Path settings = site.resolve("src/main/resources/application.yml");
        Files.write(settings, Files.readAllLines(settings).stream()
                .filter(line -> !line.strip().startsWith("password-hash:")).toList());

        assertThat(yaml(site, "aquila", "cms", "admin", "password-hash")).isNull();
        assertThat(yaml(site, "aquila", "cms", "admin", "username")).isEqualTo("admin");
        assertThat(site.resolve("src/test/java/com/acme/shop/ApplicationTest.java")).content()
                .contains("\"aquila.cms.admin.password-hash={noop}test-only\"");
    }

    @Test
    void theReadmeSaysWhatToKnowBeforeTheSiteGoesPublic() throws IOException {
        assertThat(section(written(), "Changing the admin password"))
                .contains("public repository", "AQUILA_CMS_ADMIN_PASSWORDHASH");
    }

    @Test
    void theReadmePointsToTheDocumentation() throws IOException {
        Path site = written();

        assertThat(Files.readString(site.resolve("README.md")).lines().limit(8))
                .anyMatch(line -> line.contains("https://docs.aquila-cms.dev/start/first-site"));
        assertThat(section(site, "Your first content type"))
                .contains("https://docs.aquila-cms.dev/basics/content-types");
        assertThat(section(site, "Adding a module")).contains("https://docs.aquila-cms.dev/pages/overview");
    }

    @Test
    void theReadmesOfASiteWithPagesPointToTheDocumentation() throws IOException {
        Path site = written(PAGE);

        assertThat(section(site, "Adding a module")).contains("https://docs.aquila-cms.dev/pages/overview");
        assertThat(Files.readString(site.resolve("README-pages.md")).lines().limit(8))
                .anyMatch(line -> line.contains("https://docs.aquila-cms.dev/pages/overview"));
    }

    @Test
    void theReadmeExplainsTheFirstRun() throws IOException {
        assertThat(section(written(), "Running it"))
                .contains("Using generated security password", "aquila run --port 8081", "`server.port`");
    }

    @Test
    void theReadmeOfAPlainSiteSaysHowToAddThePagesModule() throws IOException {
        String adding = section(written(), "Adding a module");

        assertThat(adding)
                .contains("<aquila-page.version>" + PAGE.version() + "</aquila-page.version>")
                .contains("<groupId>" + PAGE.groupId() + "</groupId>")
                .contains("<artifactId>" + PAGE.artifactId() + "</artifactId>")
                .contains("<version>${" + PAGE.versionProperty() + "}</version>")
                .contains("made for Aquila 9.8.7")
                .contains("src/main/resources/templates/pages/content.html")
                .doesNotContain("…</");
        // The template file it shows is a shorter version of the one that --with page writes.
        String shown = adding.substring(adding.indexOf("```html\n") + 8);
        shown = shown.substring(0, shown.indexOf("```"));
        assertThat(shown).contains("<aquila:slot name=\"content\"/>");
        Path real = temp.resolve("with-page");
        SiteWriter.write(spec(real, "Shop", "admin", PAGE));
        assertThat(Files.readAllLines(real.resolve("src/main/resources/templates/pages/content.html")))
                .containsSubsequence(shown.lines().toList());
    }

    @Test
    void theReadmeOfASiteWithPagesPointsToItsOwnGuide() throws IOException {
        assertThat(section(written(PAGE), "Adding a module"))
                .contains("README-pages.md")
                .doesNotContain("```");
    }

    /** The text of README.md under this heading. */
    private static String section(Path site, String heading) throws IOException {
        String readme = Files.readString(site.resolve("README.md"));
        assertThat(readme).containsOnlyOnce("\n## " + heading + "\n");
        String text = readme.substring(readme.indexOf("\n## " + heading + "\n") + 1);
        int next = text.indexOf("\n## ");
        return next < 0 ? text : text.substring(0, next);
    }

    @Test
    void theYamlParses() throws IOException {
        Path site = temp.resolve("shop");

        SiteWriter.write(spec(site, "Tom's \"Shop\": #1", "ad:min"));

        assertThat(yaml(site, "aquila", "cms", "site-name")).isEqualTo("Tom's \"Shop\": #1");
        assertThat(yaml(site, "aquila", "cms", "admin", "username")).isEqualTo("ad:min");
        assertThat(yaml(site, "aquila", "cms", "admin", "password-hash")).isEqualTo(HASH);
        assertThat(yaml(site, "spring", "datasource", "url")).isEqualTo("jdbc:h2:file:./data/shop");
    }

    @Test
    void awkwardValuesCannotBreakAFile() throws Exception {
        List<String> awkward = List.of("a\\b\\", "- [x] {y}", "R&D <b>\"'&amp;", "line\nbreak\ttab\u0007\u2028",
                "Zoë 店 😀", "$1 \\1 $", "{{name}}", "]]> --> }}", "yes", " # ");
        for (int i = 0; i < awkward.size(); i++) {
            String value = awkward.get(i);
            Path site = temp.resolve("site" + i);

            SiteWriter.write(spec(site, "Shop", value));

            assertThat(yaml(site, "aquila", "cms", "admin", "username")).isEqualTo(value);
        }

        // The site's display name is in the pom and the welcome page too.
        Path site = temp.resolve("named");
        String name = "R&D <b>\"Tom's\"</b> ]]> {{name}} $1";
        SiteWriter.write(spec(site, name, "admin"));

        assertThat(at(xml(site.resolve("pom.xml")), "/project/name")).isEqualTo(name);
        assertThat(yaml(site, "aquila", "cms", "site-name")).isEqualTo(name);
        assertThat(site.resolve("src/main/resources/static/index.html")).content()
                .contains("<h1>R&amp;D &lt;b&gt;&quot;Tom&#39;s&quot;&lt;/b&gt;")
                .doesNotContain("<b>");
    }

    /** Spring replaces ${...} in the values of application.yml; a backslash before it says "as written". */
    @Test
    void aDollarAndBraceInAValueAreMarkedAsPlainTextForSpring() throws IOException {
        Path site = temp.resolve("shop");

        SiteWriter.write(spec(site, "Shop", "a${user.name}b"));

        assertThat(yaml(site, "aquila", "cms", "admin", "username")).isEqualTo("a\\${user.name}b");
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "files are not marked as programs there")
    void mvnwIsExecutable() throws IOException {
        Path site = written();

        assertThat(site.resolve("mvnw")).isExecutable();
        assertThat(Files.isExecutable(site.resolve("pom.xml"))).isFalse();
    }

    @Test
    void theWrapperIsScriptOnly() throws IOException {
        Path site = written();

        assertThat(site.resolve(".mvn/wrapper/maven-wrapper.properties")).content()
                .contains("distributionType=only-script");
        assertThat(filesIn(site)).noneMatch(file -> file.endsWith(".jar"));
    }

    @Test
    void theFolderMayHaveSpacesAndOtherLettersInItsPath() throws IOException {
        Path site = temp.resolve("my sites").resolve("Café 店").resolve("shop");

        SiteWriter.write(spec(site));

        assertThat(site.resolve("src/main/java/com/acme/shop/Application.java")).exists();
    }

    @Test
    void refusesAFolderThatHasFiles() throws IOException {
        Path site = Files.createDirectory(temp.resolve("shop"));
        Files.writeString(site.resolve("pom.xml"), "mine");

        assertThatThrownBy(() -> SiteWriter.write(spec(site)))
                .isInstanceOf(UsageError.class)
                .hasMessageContaining("shop");

        assertThat(filesIn(site)).containsExactly("pom.xml");
        assertThat(site.resolve("pom.xml")).hasContent("mine");
    }

    @Test
    void refusesAFileOfThatName() throws IOException {
        Path file = Files.writeString(temp.resolve("shop"), "mine");

        assertThatThrownBy(() -> SiteWriter.write(spec(file))).isInstanceOf(UsageError.class);

        assertThat(file).hasContent("mine");
    }

    @Test
    void refusesAFolderInsideAFile() throws IOException {
        Path file = Files.writeString(temp.resolve("notes.txt"), "mine");
        Path site = file.resolve("shop");

        assertThatThrownBy(() -> SiteWriter.write(spec(site)))
                .isInstanceOf(UsageError.class)
                .hasMessageContaining(site.toString())
                .hasMessageContaining(file + " is not a folder");

        assertThat(file).hasContent("mine");
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "a folder cannot be closed to writing this way there")
    void refusesAnEmptyFolderItMayNotWriteIn() throws IOException {
        Path site = Files.createDirectory(temp.resolve("shop"));
        assertThat(site.toFile().setWritable(false)).isTrue();
        try {
            assumeFalse(Files.isWritable(site), "the user running the tests may write anywhere");
            assertThatThrownBy(() -> SiteWriter.write(spec(site)))
                    .isInstanceOf(UsageError.class)
                    .hasMessageContaining(site.toString())
                    .hasMessageContaining("permission");
        } finally {
            site.toFile().setWritable(true);
        }
        assertThat(site).isEmptyDirectory();
    }

    @Test
    void theHashIsNotInTheTextOfASpec() {
        assertThat(spec(temp).toString()).contains("shop").doesNotContain("bcrypt").doesNotContain("$2a");
    }

    @Test
    void anEmptyExistingFolderIsUsed() throws IOException {
        Path site = Files.createDirectory(temp.resolve("shop"));

        SiteWriter.write(spec(site));

        assertThat(site.resolve("pom.xml")).exists();
    }

    @Test
    void aFailureLeavesNothingBehind() throws IOException {
        Path sibling = Files.createDirectory(temp.resolve("sibling"));
        Files.writeString(sibling.resolve("keep.txt"), "mine");
        Path existing = Files.createDirectory(temp.resolve("existing"));
        Path created = temp.resolve("new parent").resolve("shop");

        for (Path site : List.of(existing, created)) {
            List<Path> seen = new ArrayList<>();
            assertThatThrownBy(() -> SiteWriter.write(spec(site), file -> {
                assertThat(file).exists();
                seen.add(file);
                if (seen.size() == 3) {
                    throw new IllegalStateException("on purpose");
                }
            })).hasMessage("on purpose");
            assertThat(seen).hasSize(3);
        }

        assertThat(existing).isEmptyDirectory();
        assertThat(created.getParent()).doesNotExist();
        assertThat(sibling.resolve("keep.txt")).hasContent("mine");
    }

    @Test
    void aFailureDoesNotDeleteAFileSomeoneElsePutThere() throws IOException {
        Path site = temp.resolve("shop");

        // It appears after the writing has begun, at a path the writer has still to reach.
        assertThatThrownBy(() -> SiteWriter.write(spec(site), file -> {
            try {
                Files.writeString(site.resolve("README.md"), "mine");
            } catch (IOException e) {
                throw new AssertionError(e);
            }
        })).isInstanceOf(java.io.UncheckedIOException.class);

        assertThat(filesIn(site)).containsExactly("README.md");
        assertThat(site.resolve("README.md")).hasContent("mine");
    }

    @Test
    void aPlaceholderNobodyKnowsIsAFault() {
        assertThatThrownBy(() -> SiteWriter.fill("a {{nmae}} b", Map.of("name", "shop"), "pom.xml"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("{{nmae}}")
                .hasMessageContaining("pom.xml");
    }

    @Test
    void aPlaceholderThatIsNotClosedIsAFault() {
        assertThatThrownBy(() -> SiteWriter.fill("a {{name} b", Map.of("name", "shop"), "pom.xml"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("pom.xml");
    }

    @Test
    void aModuleWithNoTemplateIsAFaultAndLeavesNothing() {
        Path site = temp.resolve("shop");
        var unknown = new Catalogue.Module("nope", "a", "b", "1", "b.version");

        assertThatThrownBy(() -> SiteWriter.write(spec(site, "Shop", "admin", unknown)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("templates/nope/files.txt");

        assertThat(site).doesNotExist();
    }

    @Test
    void noGeneratedFileMentionsPlayOrLaravel() throws IOException {
        Path site = written(PAGE);

        for (String file : filesIn(site)) {
            assertThat(site.resolve(file)).content().as(file)
                    .doesNotContainPattern(Pattern.compile("\\bPlay\\b|Laravel|Blade|Artisan|Eloquent"));
        }
    }

    /**
     * No default password: the one bcrypt hash in a new site is the one it was given. This also covers the demo
     * site's hash of a well-known password, without writing that hash down here.
     */
    @Test
    void theOnlyPasswordHashIsTheOneGiven() throws IOException {
        Path site = written(PAGE);

        for (String file : filesIn(site)) {
            String rest = Files.readString(site.resolve(file)).replace(HASH, "");
            assertThat(rest).as(file).doesNotContainPattern("\\$2[abxy]?\\$\\d\\d");
        }
        assertThat(site.resolve("src/main/resources/application.yml")).content().containsOnlyOnce(HASH);
    }

    private Path written(Catalogue.Module... modules) {
        Path site = temp.resolve("shop");
        SiteWriter.write(spec(site, "Shop", "admin", modules));
        return site;
    }

    private static SiteSpec spec(Path directory) {
        return spec(directory, "Shop", "admin");
    }

    private static SiteSpec spec(Path directory, String displayName, String adminUser, Catalogue.Module... modules) {
        return new SiteSpec("shop", displayName, "com.acme.shop", directory, List.of(modules), adminUser, HASH, "9.8.7");
    }

    /** The files in a folder, as paths relative to it with forward slashes. */
    private static List<String> filesIn(Path folder) throws IOException {
        try (Stream<Path> all = Files.walk(folder)) {
            return all.filter(Files::isRegularFile)
                    .map(file -> folder.relativize(file).toString().replace('\\', '/'))
                    .toList();
        }
    }

    private static Object yaml(Path site, String... keys) throws IOException {
        Object value = new Yaml().load(Files.readString(site.resolve("src/main/resources/application.yml")));
        for (String key : keys) {
            value = ((Map<?, ?>) value).get(key);
        }
        return value;
    }

    private static Document xml(Path file) throws Exception {
        // Not namespace-aware (the default), so the paths below need no prefix.
        return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file.toFile());
    }

    private static String at(Document document, String path) throws Exception {
        return XPathFactory.newInstance().newXPath().evaluate(path, document);
    }
}
