package dev.aquilacms.cli;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Optional;
import java.util.Properties;

/**
 * What the tool can put in a new site: the Aquila version the site is built on, and the modules it knows, each with the
 * version that goes with that Aquila version. All of it comes from {@code catalogue.properties} inside the jar, which
 * only this class reads; a new module is a few more lines there, with no code.
 */
final class Catalogue {

    /**
     * A module that can be added to a site. {@code versionProperty} is the name of the Maven property that holds its
     * version in the site's {@code pom.xml}.
     */
    record Module(String name, String groupId, String artifactId, String version, String versionProperty) {
    }

    private final Properties properties;

    Catalogue(Properties properties) {
        this.properties = properties;
    }

    static Catalogue load() {
        Properties properties = new Properties();
        try (InputStream in = Catalogue.class.getResourceAsStream("/catalogue.properties")) {
            properties.load(in);
        } catch (IOException e) {
            // The file is inside our own jar, so this is a fault in the tool, not something the user did.
            throw new UncheckedIOException(e);
        }
        return new Catalogue(properties);
    }

    String aquilaVersion() {
        return required("aquila.version");
    }

    /** The module of that name, or empty if there is none. */
    Optional<Module> module(String name) {
        String prefix = "module." + name + ".";
        String artifactId = properties.getProperty(prefix + "artifactId");
        if (artifactId == null) {
            return Optional.empty();
        }
        return Optional.of(new Module(name,
                required(prefix + "groupId"),
                artifactId,
                required(prefix + "version"),
                artifactId + ".version"));
    }

    /** The names of the modules, in alphabetical order. */
    List<String> moduleNames() {
        return properties.stringPropertyNames().stream()
                .filter(key -> key.startsWith("module.") && key.endsWith(".artifactId"))
                .map(key -> key.substring("module.".length(), key.length() - ".artifactId".length()))
                .sorted()
                .toList();
    }

    /** Stops here if a line was forgotten: a null would end up in a site's pom.xml as the word "null". */
    private String required(String key) {
        String value = properties.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("catalogue.properties has no value for " + key);
        }
        return value;
    }
}
