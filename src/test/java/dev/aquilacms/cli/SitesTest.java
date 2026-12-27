package dev.aquilacms.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SitesTest {

    @TempDir
    Path temp;

    private Path site;

    @BeforeEach
    void writeASite() {
        site = temp.resolve("my sites/shop");
        SiteWriter.write(new SiteSpec("shop", "Shop", "com.acme.shop", site, List.of(), "admin",
                "{bcrypt}$2a$10$abcdefghijklmnopqrstuv", "9.8.7"));
    }

    @Test
    void aSiteIsFoundFromItsFolderAndFromInsideIt() {
        assertThat(Sites.find(site)).contains(site);
        assertThat(Sites.find(site.resolve("src/main/java"))).contains(site);
    }

    @Test
    void anEmptyFolderIsNoSite() throws IOException {
        assertThat(Sites.find(Files.createDirectory(temp.resolve("empty")))).isEmpty();
    }

    @Test
    void anotherMavenProjectIsNoSite() throws IOException {
        Path other = Files.createDirectory(temp.resolve("other"));
        Files.writeString(other.resolve("pom.xml"), """
                <project>
                  <artifactId>aquila-cms</artifactId>
                  <!-- <dependency><artifactId>aquila-cms</artifactId></dependency> -->
                  <dependencyManagement><dependencies>
                    <dependency><artifactId>aquila-cms</artifactId></dependency>
                  </dependencies></dependencyManagement>
                  <dependencies><dependency><artifactId>h2</artifactId></dependency></dependencies>
                </project>
                """);

        assertThat(Sites.find(other)).isEmpty();
    }

    @Test
    void aBrokenPomIsNamed() throws IOException {
        Files.writeString(site.resolve("pom.xml"), "<project><dependencies></project>");

        assertThatThrownBy(() -> Sites.find(site))
                .isInstanceOf(UsageError.class)
                .hasMessageContaining(site.resolve("pom.xml").toString());
    }

    @Test
    void thePortIs8080UnlessTheSiteSaysOtherwise() throws IOException {
        assertThat(port(Map.of())).isEqualTo(8080);

        settings("");
        assertThat(port(Map.of())).isEqualTo(8080);
        settings("server:\n  address: localhost\n");
        assertThat(port(Map.of())).isEqualTo(8080);
        Files.delete(site.resolve("src/main/resources/application.yml"));
        assertThat(port(Map.of())).isEqualTo(8080);
    }

    @Test
    void thePortIsReadHoweverItIsWritten() throws IOException {
        for (String yaml : List.of(
                "server:\n  port: 9090\n",
                "server:\n  # port: 1\n  port: \"9090\" # ours\n",
                "server: {port: 9090}\n",
                "server.port: 9090\n",
                "management:\n  server:\n    port: 1\nserver:\n  port: 9090\n",
                "server:\n  port: 9090\n---\nspring.config.activate.on-profile: prod\nserver:\n  port: 1\n",
                "server:\n  port: ${PORT:9090}\n")) {
            settings(yaml);
            assertThat(port(Map.of())).as(yaml).isEqualTo(9090);
        }
    }

    @Test
    void theEnvironmentCanSetThePortAsItDoesForSpring() throws IOException {
        settings("server:\n  port: ${PORT:9090}\n");

        assertThat(port(Map.of("PORT", "7070"))).isEqualTo(7070);
        assertThat(port(Map.of("PORT", "7070", "SERVER_PORT", "6060"))).isEqualTo(6060);
    }

    @Test
    void aPortThatCannotBeKnownAsksForOne() throws IOException {
        for (String port : List.of("${PORT}", "0", "-1", "70000", "http", "[1, 2]")) {
            settings("server:\n  port: " + port + "\n");
            assertThatThrownBy(() -> port(Map.of())).as(port)
                    .isInstanceOf(UsageError.class)
                    .hasMessageContaining("server.port")
                    .hasMessageContaining("--port");
        }
        settings("server: [\n");
        assertThatThrownBy(() -> port(Map.of()))
                .isInstanceOf(UsageError.class)
                .hasMessageContaining("application.yml");
    }

    @Test
    void aquilaIsMissingWhenMavenLookedForItInVain() throws IOException {
        Path repository = Files.createDirectory(temp.resolve("repository"));
        assertThat(Sites.aquilaIsMissing(site, repository)).as("Maven never looked here").isFalse();

        Path parent = Files.createDirectories(repository.resolve("dev/aquila-cms/aquila-cms-parent/9.8.7"));
        Files.createFile(parent.resolve("aquila-cms-parent-9.8.7.pom.lastUpdated"));
        assertThat(Sites.aquilaIsMissing(site, repository)).as("the parent").isTrue();

        Files.createFile(parent.resolve("aquila-cms-parent-9.8.7.pom"));
        assertThat(Sites.aquilaIsMissing(site, repository)).as("found").isFalse();

        // Its version is written as ${aquila.version}.
        Files.createDirectories(repository.resolve("dev/aquila-cms/aquila-cms/9.8.7"));
        assertThat(Sites.aquilaIsMissing(site, repository)).as("the CMS").isTrue();
    }

    private int port(Map<String, String> environment) {
        return Sites.port(site, environment);
    }

    private void settings(String yaml) throws IOException {
        Files.writeString(site.resolve("src/main/resources/application.yml"), yaml);
    }
}
