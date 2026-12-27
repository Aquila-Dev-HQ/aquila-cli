package dev.aquilacms.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.io.TempDir;
import org.yaml.snakeyaml.Yaml;

/**
 * What {@code aquila new} writes is a site: it builds, starts and lets its creator in. Slow, because it really does
 * that. Maven takes the Aquila packages from {@code ~/.m2}, or from Maven Central if they are not there yet.
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class GeneratedSiteIT {

    @TempDir
    static Path temp;

    /** With a space, as in "My Documents". */
    private static Path folder;

    @BeforeAll
    static void makeFolder() throws Exception {
        folder = Files.createDirectory(temp.resolve("my sites"));
    }

    @Test
    @Order(1)
    void aNewSiteBuildsStartsAndLetsItsCreatorIn() throws Exception {
        String password = "p@ss \"word\" $1: #x";
        // Through the packaged jar, as a user runs it.
        Finished created = Finished.jar(folder, "new", "shop", "--password", password);
        assertThat(created.exitCode()).as(created.output()).isZero();
        Path shop = folder.resolve("shop");

        Finished build = Finished.run(shop, 10, List.of("./mvnw", "-q", "verify"));
        assertThat(build.exitCode()).as(build.output()).isZero();

        try (RunningSite site = RunningSite.start(shop, RunningSite.testPort())) {
            HttpResponse<String> welcome = site.get("/");
            assertThat(welcome.statusCode()).isEqualTo(200);
            assertThat(welcome.body()).contains("Shop").contains("href=\"/cms/admin/\"");
            assertThat(site.get("/cms/admin/").statusCode()).isEqualTo(200);

            assertThat(site.get("/cms/api/admin/types").statusCode()).as("types without a login").isEqualTo(401);
            assertThat(site.login("admin", "wrong-password")).isEqualTo(401);
            assertThat(site.login("admin", password)).isEqualTo(200);

            HttpResponse<String> types = site.getAsAdmin("/cms/api/admin/types");
            assertThat(types.statusCode()).isEqualTo(200);
            assertThat(json(types)).as("the content types of a new site").isEmpty();
        }
    }

    /** Looks at what the first test's run left behind. */
    @Test
    @Order(2)
    void theDataFolderIsInsideTheSite() throws Exception {
        try (Stream<Path> data = Files.list(folder.resolve("shop/data"))) {
            assertThat(data).extracting(file -> file.getFileName().toString()).contains("shop.mv.db");
        }
        assertThat(folder.resolve("data")).doesNotExist();
    }

    @Test
    @Order(3)
    void aSiteWithPagesListsItsTemplateFile() throws Exception {
        String user = "zoë: \"店\"";
        String password = "Zoë's 店 ${HOME} \\ pw";
        StringWriter output = new StringWriter();
        int exitCode = AquilaCli.run(folder,
                new String[] {"new", "pages-site", "--with", "page", "--admin-user", user, "--password", password},
                new PrintWriter(output), new PrintWriter(output));
        assertThat(exitCode).as(output.toString()).isZero();

        try (RunningSite site = RunningSite.start(folder.resolve("pages-site"), RunningSite.testPort())) {
            assertThat(site.get("/").body()).contains("Pages Site");
            assertThat(site.login(user, password)).isEqualTo(200);

            HttpResponse<String> files = site.getAsAdmin("/cms/api/admin/page/template-files");
            assertThat(files.statusCode()).isEqualTo(200);
            assertThat(json(files)).anySatisfy(file -> assertThat(file)
                    .containsEntry("view", "pages/content")
                    .containsEntry("slots", List.of("content")));
        }
    }

    /** A JSON list of objects. JSON is nearly a part of YAML, so the YAML reader the tests have can read it. */
    private static List<Map<String, Object>> json(HttpResponse<String> response) {
        return new Yaml().load(response.body());
    }
}
