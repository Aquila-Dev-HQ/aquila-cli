package dev.aquilacms.cli;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Writes a new site: copies the template folders inside the jar ({@code templates/site}, then one per module) and
 * fills in their <code>{{placeholders}}</code>. The folder {@code templates/parts} is not copied: it holds pieces of
 * text that become the value of a placeholder.
 *
 * <p>Each template folder has a {@code files.txt} that lists its files, because a folder inside a jar cannot be listed
 * the way one on disk can. A line is <code>source -> target [fill] [exec]</code>: {@code fill} replaces the
 * placeholders in the content (in the target path they always are), {@code exec} makes the file executable.
 */
final class SiteWriter {

    private static final Pattern MANIFEST_LINE = Pattern.compile("(\\S+) -> (\\S+)((?: fill| exec)*)");
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{(\\w+)}}");

    private final SiteSpec spec;
    private final Path root;
    private final Consumer<Path> afterEachFile;
    /** The folders and files made so far, in that order. This, and nothing else, is what a failure deletes. */
    private final List<Path> made = new ArrayList<>();

    private SiteWriter(SiteSpec spec, Consumer<Path> afterEachFile) {
        this.spec = spec;
        this.root = spec.directory().toAbsolutePath();
        this.afterEachFile = afterEachFile;
    }

    /**
     * Writes the site into {@code spec.directory()}, which must not exist yet or be empty; otherwise this is a
     * {@link UsageError}. If anything fails, what was written is deleted again.
     */
    static void write(SiteSpec spec) {
        write(spec, file -> { });
    }

    /** The same, calling {@code afterEachFile} after every file, so that a test can fail half-way. */
    static void write(SiteSpec spec, Consumer<Path> afterEachFile) {
        new SiteWriter(spec, afterEachFile).write();
    }

    private void write() {
        try {
            checkIsFree(root);
            makeRoot();
            copyTemplate("site");
            for (Catalogue.Module module : spec.modules()) {
                copyTemplate(module.name());
            }
        } catch (AccessDeniedException e) {
            deleteWhatWasMade(e);
            throw notPermitted(root);
        } catch (IOException e) {
            deleteWhatWasMade(e);
            throw new UncheckedIOException(e);
        } catch (RuntimeException | Error e) {
            deleteWhatWasMade(e);
            throw e;
        }
    }

    /** A {@link UsageError} if a site cannot go into this folder because something is there already. */
    static void checkIsFree(Path folder) {
        if (!Files.exists(folder)) {
            return;
        }
        if (!Files.isDirectory(folder)) {
            throw new UsageError(folder + " already exists and is not a folder. Choose another name.");
        }
        try (Stream<Path> content = Files.list(folder)) {
            if (content.findAny().isPresent()) {
                throw new UsageError("The folder " + folder + " already exists and is not empty. "
                        + "Choose another name, or empty it first.");
            }
        } catch (AccessDeniedException e) {
            throw notPermitted(folder);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Makes the site's folder. That this cannot be done is about where the user is, not a fault in the tool. */
    private void makeRoot() throws IOException {
        for (Path parent = root.getParent(); parent != null; parent = parent.getParent()) {
            if (Files.exists(parent) && !Files.isDirectory(parent)) {
                throw new UsageError("Cannot create the folder " + root + ": " + parent + " is not a folder.");
            }
        }
        try {
            makeFolder(root);
        } catch (AccessDeniedException e) {
            throw e; // write() has the message for this one
        } catch (FileSystemException e) {
            // For example a read-only disk. The reason is the operating system's own words.
            throw new UsageError("Cannot create the folder " + root + ": "
                    + (e.getReason() != null ? e.getReason() : e.getClass().getSimpleName()) + ".");
        }
    }

    private static UsageError notPermitted(Path folder) {
        return new UsageError("Cannot create a site in " + folder + ": you have no permission to write there. "
                + "Try it in a folder of your own.");
    }

    private void copyTemplate(String template) throws IOException {
        String folder = "/templates/" + template + "/";
        for (String line : new String(read(folder + "files.txt"), StandardCharsets.UTF_8).lines().toList()) {
            if (line.isBlank()) {
                continue;
            }
            Matcher parts = MANIFEST_LINE.matcher(line);
            if (!parts.matches()) {
                throw new IllegalStateException("A bad line in " + folder + "files.txt: " + line);
            }
            List<String> flags = List.of(parts.group(3).strip().split(" "));
            copyFile(folder + parts.group(1), parts.group(2), flags.contains("fill"), flags.contains("exec"));
        }
    }

    private void copyFile(String source, String targetPattern, boolean fill, boolean exec) throws IOException {
        String target = fill(targetPattern, names(), source);
        byte[] content = read(source);
        if (fill) {
            String text = new String(content, StandardCharsets.UTF_8);
            content = fill(text, valuesFor(target), source).getBytes(StandardCharsets.UTF_8);
        } else if (new String(content, StandardCharsets.ISO_8859_1).contains("{{")) {
            throw new IllegalStateException(source + " has a placeholder, but files.txt does not mark it \"fill\"");
        }

        Path file = root.resolve(target);
        makeFolder(file.getParent());
        // createFile fails if the file is there already, so a file that is not ours is neither overwritten nor, after
        // a failure, deleted.
        Files.createFile(file);
        made.add(file);
        Files.write(file, content);
        if (exec && !file.toFile().setExecutable(true, false)) {
            throw new IOException("Could not make " + file + " executable");
        }
        afterEachFile.accept(file);
    }

    private static byte[] read(String resource) throws IOException {
        try (InputStream in = SiteWriter.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("The tool's jar has no " + resource);
            }
            return in.readAllBytes();
        }
    }

    /** Like {@link Files#createDirectories}, but remembers which folders it had to make. */
    private void makeFolder(Path folder) throws IOException {
        if (Files.isDirectory(folder)) {
            return;
        }
        if (folder.getParent() != null) {
            makeFolder(folder.getParent());
        }
        Files.createDirectory(folder);
        made.add(folder);
    }

    /** Newest first, so that a folder is empty by the time its turn comes. */
    private void deleteWhatWasMade(Throwable failure) {
        for (Path path : made.reversed()) {
            try {
                Files.deleteIfExists(path);
            } catch (IOException e) {
                // Go on with the rest, and keep the failure that started this as the one reported.
                failure.addSuppressed(e);
            }
        }
    }

    // ---- placeholders ----

    /**
     * Replaces each placeholder in the text by its value. It goes through the text once, so a value that looks like a
     * placeholder itself stays as it is. A placeholder with no value, or a stray <code>{{</code>, is a fault in the
     * template: {@code source} says in which file.
     */
    static String fill(String text, Map<String, String> values, String source) {
        StringBuilder filled = new StringBuilder();
        int end = 0;
        Matcher placeholder = PLACEHOLDER.matcher(text);
        while (placeholder.find()) {
            String value = values.get(placeholder.group(1));
            if (value == null) {
                throw new IllegalStateException(source + " has an unknown placeholder " + placeholder.group());
            }
            filled.append(literal(text.substring(end, placeholder.start()), source)).append(value);
            end = placeholder.end();
        }
        return filled.append(literal(text.substring(end), source)).toString();
    }

    private static String literal(String text, String source) {
        if (text.contains("{{")) {
            throw new IllegalStateException(source + " has a {{ that does not begin a placeholder");
        }
        return text;
    }

    /** The values as they must be written in a file of this kind, so that none of them can break it. */
    private Map<String, String> valuesFor(String target) throws IOException {
        String type = target.substring(target.lastIndexOf('.') + 1);
        return switch (type) {
            case "yml" -> allValues(SiteWriter::yaml);
            case "html" -> allValues(SiteWriter::xml);
            case "xml" -> {
                Map<String, String> values = allValues(SiteWriter::xml);
                values.put("moduleProperties", moduleProperties());
                values.put("moduleDependencies", moduleDependencies());
                yield values;
            }
            case "md" -> {
                Map<String, String> values = new HashMap<>(names());
                values.put("addingAModule", addingAModule());
                yield values;
            }
            // Java and the rest get the names only, as does Markdown but for the piece above. The values that can hold
            // any character would need an escaping of their own there, so using one is an unknown placeholder.
            default -> names();
        };
    }

    /** The values that are safe as they are: they passed the checks in {@link Names}, or are the tool's own. */
    private Map<String, String> names() {
        return Map.of(
                "name", spec.name(),
                "package", spec.javaPackage(),
                "packagePath", spec.javaPackage().replace('.', '/'),
                "aquilaVersion", spec.aquilaVersion());
    }

    private Map<String, String> allValues(UnaryOperator<String> escape) {
        Map<String, String> values = new HashMap<>(names());
        values.put("displayName", spec.displayName());
        values.put("adminUser", spec.adminUser());
        values.put("passwordHash", spec.passwordHash());
        values.replaceAll((name, value) -> escape.apply(value));
        return values;
    }

    /** One line per module, each beginning with the line break, so that no module leaves no trace. */
    private String moduleProperties() {
        return spec.modules().stream()
                .map(module -> "\n    <%1$s>%2$s</%1$s>".formatted(module.versionProperty(), xml(module.version())))
                .collect(Collectors.joining());
    }

    private String moduleDependencies() {
        return spec.modules().stream()
                .map(module -> """

                            <dependency>
                              <groupId>%s</groupId>
                              <artifactId>%s</artifactId>
                              <version>${%s}</version>
                            </dependency>\
                        """.formatted(module.groupId(), module.artifactId(), module.versionProperty())
                        .stripTrailing())
                .collect(Collectors.joining());
    }

    /**
     * The section of README.md about modules, which depends on whether the site has the pages module already. All
     * that is filled in are checked names and a version from the catalogue, so it is safe in Markdown.
     */
    private String addingAModule() throws IOException {
        boolean hasPages = spec.modules().stream().anyMatch(module -> module.name().equals("page"));
        String source = "/templates/parts/" + (hasPages ? "has-pages.md" : "add-pages.md");
        Map<String, String> values = new HashMap<>(names());
        values.put("pagesVersion", Catalogue.load().module("page").orElseThrow().version());
        // Without its last line break: the README has one after the placeholder.
        return fill(new String(read(source), StandardCharsets.UTF_8), values, source).stripTrailing();
    }

    /** For XML and HTML, in text and in a quoted attribute. */
    private static String xml(String value) {
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    /**
     * For application.yml, inside double quotes. Two programs read the value: YAML first, and then Spring, which
     * replaces <code>${...}</code> by another setting unless a backslash comes before it.
     */
    private static String yaml(String value) {
        String forSpring = value.replace("${", "\\${");
        StringBuilder escaped = new StringBuilder();
        forSpring.chars().forEach(c -> {
            if (c == '\\' || c == '"') {
                escaped.append('\\').append((char) c);
            } else if (Character.isISOControl(c) || c == 0x2028 || c == 0x2029 || c == 0xFEFF) {
                // Line breaks (YAML has more of them than Java) and characters that YAML refuses.
                escaped.append("\\u%04X".formatted(c));
            } else {
                escaped.append((char) c);
            }
        });
        return escaped.toString();
    }
}
