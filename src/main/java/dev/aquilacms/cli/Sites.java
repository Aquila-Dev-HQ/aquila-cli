package dev.aquilacms.cli;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;

/** What the tool reads from a site that exists: where it is, its port, and which Aquila packages it needs. */
final class Sites {

    private static final int USUAL_PORT = 8080;
    private static final String AQUILA_GROUP = "dev.aquila-cms";

    // ${PORT} or ${PORT:8080}: Spring puts in the value of PORT, or else what follows the colon.
    private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{([^:{}]+)(?::([^{}]*))?}");
    // ${aquila.version} in a pom.xml.
    private static final Pattern POM_PROPERTY = Pattern.compile("\\$\\{([^{}]+)}");

    private Sites() {
    }

    /** The site this folder belongs to: the nearest folder, from here upwards, whose pom.xml depends on aquila-cms. */
    static Optional<Path> find(Path start) {
        for (Path folder = start.toAbsolutePath().normalize(); folder != null; folder = folder.getParent()) {
            Path pom = folder.resolve("pom.xml");
            if (Files.isRegularFile(pom) && dependencies(read(pom)).stream()
                    .anyMatch(dependency -> "aquila-cms".equals(text(dependency, "artifactId")))) {
                return Optional.of(folder);
            }
        }
        return Optional.empty();
    }

    /** The port the site will listen on: {@code server.port} in its application.yml, else 8080. */
    static int port(Path site) {
        return port(site, System.getenv());
    }

    /** The same with other environment variables, for tests. */
    static int port(Path site, Map<String, String> environment) {
        // Spring lets this variable win over the file, and the site gets the same environment as the tool.
        String port = environment.get("SERVER_PORT");
        String source = "the environment variable SERVER_PORT";
        if (port == null) {
            port = portInSettings(site.resolve("src/main/resources/application.yml"));
            source = "server.port in application.yml";
        }
        if (port == null) {
            return USUAL_PORT;
        }
        Matcher placeholder = PLACEHOLDER.matcher(port.strip());
        String value = placeholder.matches()
                ? environment.getOrDefault(placeholder.group(1), placeholder.group(2))
                : port.strip();
        if (value != null && value.matches("\\d{1,5}")) {
            int number = Integer.parseInt(value);
            if (number >= 1 && number <= Ports.LAST) {
                return number;
            }
        }
        throw new UsageError("Cannot tell the site's port: " + source + " is \"" + port
                + "\". Choose one with: aquila run --port " + USUAL_PORT);
    }

    private static String portInSettings(Path settings) {
        if (!Files.exists(settings)) {
            return null;
        }
        String port = null;
        // SafeConstructor: plain maps, lists and values only; a file cannot make it create other objects.
        Yaml yaml = new Yaml(new SafeConstructor(new LoaderOptions()));
        try (Reader reader = Files.newBufferedReader(settings)) {
            // Lines of --- divide the file into documents. Of those that apply, the last to name a port wins.
            for (Object document : yaml.loadAll(reader)) {
                // One for a Spring profile ("prod") applies only when that profile is switched on.
                if (setting(document, "spring.config.activate.on-profile") == null) {
                    Object found = setting(document, "server.port");
                    port = found != null ? found.toString() : port;
                }
            }
            return port;
        } catch (YAMLException e) {
            throw new UsageError("Cannot read " + settings + ": " + firstLine(e) + ".");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A setting by its full name, which YAML may write as nested keys, as one key with dots, or as a mixture. */
    private static Object setting(Object from, String name) {
        if (!(from instanceof Map<?, ?> map)) {
            return null;
        }
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            String key = String.valueOf(entry.getKey());
            if (key.equals(name)) {
                return entry.getValue();
            }
            if (name.startsWith(key + ".")) {
                Object found = setting(entry.getValue(), name.substring(key.length() + 1));
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /**
     * Has Maven looked for an Aquila package of this site and not found it? It makes the folder of a package in its
     * local repository (~/.m2/repository, where it keeps what it downloads) before it has the package, so a folder
     * without a .pom file is the trace of a search in vain. No folder at all says nothing: the repository may have been
     * moved elsewhere.
     */
    static boolean aquilaIsMissing(Path site, Path localRepository) {
        Element project = read(site.resolve("pom.xml"));
        List<Element> packages = new ArrayList<>(dependencies(project));
        children(project, "parent").forEach(packages::add);
        return packages.stream()
                .filter(one -> AQUILA_GROUP.equals(text(one, "groupId")))
                .map(one -> localRepository.resolve(AQUILA_GROUP.replace('.', '/'))
                        .resolve(String.valueOf(text(one, "artifactId")))
                        .resolve(withProperties(String.valueOf(text(one, "version")), project)))
                .anyMatch(folder -> Files.isDirectory(folder) && !holdsAPom(folder));
    }

    private static boolean holdsAPom(Path folder) {
        try (Stream<Path> files = Files.list(folder)) {
            return files.anyMatch(file -> file.toString().endsWith(".pom"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String withProperties(String version, Element project) {
        return POM_PROPERTY.matcher(version).replaceAll(property -> Matcher.quoteReplacement(
                children(project, "properties")
                        .map(properties -> text(properties, property.group(1)))
                        .filter(value -> value != null)
                        .findFirst()
                        .orElse("unknown")));
    }

    private static List<Element> dependencies(Element project) {
        return children(project, "dependencies").flatMap(all -> children(all, "dependency")).toList();
    }

    private static Element read(Path pom) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            // A pom.xml has no DOCTYPE. Refusing one means that no file can make the parser open other files or URLs.
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            DocumentBuilder builder = factory.newDocumentBuilder();
            builder.setErrorHandler(new DefaultHandler()); // without it, Java prints errors to the terminal itself
            Document document = builder.parse(pom.toFile());
            return document.getDocumentElement();
        } catch (SAXException e) {
            throw new UsageError("Cannot read " + pom + ": " + firstLine(e));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (ParserConfigurationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Stream<Element> children(Element parent, String name) {
        List<Element> found = new ArrayList<>();
        for (Node node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element element && element.getTagName().equals(name)) {
                found.add(element);
            }
        }
        return found.stream();
    }

    /** The text of the first child element with this name; null if there is none. */
    private static String text(Element parent, String name) {
        return children(parent, name).findFirst().map(child -> child.getTextContent().strip()).orElse(null);
    }

    private static String firstLine(Exception e) {
        return String.valueOf(e.getMessage()).lines().findFirst().orElse("");
    }
}
