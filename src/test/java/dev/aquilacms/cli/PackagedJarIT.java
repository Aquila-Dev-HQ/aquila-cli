package dev.aquilacms.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Starts the finished jar as the launcher script does: is it whole, and does its manifest name the right class? */
class PackagedJarIT {

    @TempDir
    Path temp;

    @Test
    void theJarStartsOnItsOwn() throws Exception {
        Finished version = Finished.jar(temp, "--version");

        assertThat(version.exitCode()).as(version.output()).isZero();
        assertThat(version.output().strip()).matches("aquila 0\\.\\S+ \\(creates Aquila CMS 0\\.\\S+ sites\\)");
    }

    @Test
    void theJarPassesOnTheExitCodeOfAMistake() throws Exception {
        Finished mistake = Finished.jar(temp, "new", "shop");

        assertThat(mistake.exitCode()).isEqualTo(2);
        assertThat(mistake.output().strip())
                .isEqualTo("No terminal to ask for a password. Give one with --password.");
        assertThat(temp).isEmptyDirectory();
    }

    @Test
    void theJarCarriesTheLicenceAndNoticesOfWhatItShips() throws Exception {
        try (ZipFile jar = new ZipFile("target/aquila-cli.jar")) {
            List<String> legal = jar.stream().map(ZipEntry::getName)
                    .filter(name -> name.matches("(?i)META-INF/(LICENSE|NOTICE).*"))
                    .toList();
            assertThat(legal).containsExactlyInAnyOrder("META-INF/LICENSE", "META-INF/NOTICE");
            assertThat(text(jar, "META-INF/LICENSE")).isEqualTo(Files.readString(Path.of("LICENSE")));
            assertThat(text(jar, "META-INF/NOTICE"))
                    .contains("Copyright 2026 the Aquila CMS authors")
                    .contains("picocli", "spring-security-crypto", "commons-logging", "SnakeYAML")
                    // The notice that commons-logging has in its own jar.
                    .contains("Apache Commons Logging\nCopyright 2001-")
                    // BCrypt, inside spring-security-crypto, asks for its copyright and permission in every copy.
                    .contains("Copyright (c) 2006 Damien Miller", "Permission to use, copy, modify, and distribute");
        }
    }

    @Test
    void theZipHoldsTheToolAndItsLicence() throws Exception {
        try (ZipFile zip = new ZipFile(versionedZip().toFile())) {
            assertThat(zip.stream().map(ZipEntry::getName))
                    .containsExactlyInAnyOrder("aquila", "aquila.bat", "aquila-cli.jar", "LICENSE");
            assertThat(text(zip, "LICENSE")).isEqualTo(Files.readString(Path.of("LICENSE")));
        }
    }

    @Test
    void theZipIsThereWithAndWithoutItsVersionAndEachHasItsChecksum() throws Exception {
        Path versioned = versionedZip();
        Path plain = Path.of("target", "aquila-cli.zip");

        assertThat(plain).hasSameBinaryContentAs(versioned);
        for (Path zip : List.of(versioned, plain)) {
            String hash = HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(zip)));
            assertThat(zip.resolveSibling(zip.getFileName() + ".sha256").toFile())
                    .hasContent(hash + "  " + zip.getFileName());
        }
    }

    private static Path versionedZip() throws Exception {
        try (Stream<Path> files = Files.list(Path.of("target"))) {
            List<Path> zips = files.filter(file -> file.getFileName().toString().matches("aquila-cli-.*\\.zip")).toList();
            assertThat(zips).hasSize(1);
            return zips.getFirst();
        }
    }

    private static String text(ZipFile zip, String entry) throws Exception {
        return new String(zip.getInputStream(zip.getEntry(entry)).readAllBytes(), StandardCharsets.UTF_8);
    }
}
