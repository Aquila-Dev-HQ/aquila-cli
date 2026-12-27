package dev.aquilacms.cli;

import java.io.PrintWriter;
import java.nio.CharBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Stack;
import java.util.concurrent.Callable;
import java.util.regex.Pattern;

import picocli.CommandLine.Command;
import picocli.CommandLine.IParameterPreprocessor;
import picocli.CommandLine.Model.ArgSpec;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.ParentCommand;
import picocli.CommandLine.Spec;

/**
 * {@code aquila new my-site}: creates a site in a new folder of the current one. Everything the user gave is checked
 * before the first file is written, so a mistake changes nothing.
 */
@Command(name = "new", description = "Create a site in a new folder.")
class NewCommand implements Callable<Integer> {

    // What Maven accepts in a version, less the characters that mean something to it or to a file system.
    private static final Pattern VERSION = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._+-]*");

    // picocli fills these fields in from the command line before it runs the command.
    @Parameters(paramLabel = "<name>",
            description = "The site's name and folder: lower-case letters, digits and hyphens, such as my-site.")
    private String name;

    @Option(names = "--package", paramLabel = "<package>",
            description = "The Java package of the site's classes. Default: com.example.<name without hyphens>.")
    private String javaPackage;

    @Option(names = "--with", paramLabel = "<module>",
            completionCandidates = KnownModules.class,
            description = "Also add this module; may be given more than once. Known: ${COMPLETION-CANDIDATES}.")
    private List<String> with = new ArrayList<>();

    @Option(names = "--admin-user", paramLabel = "<user>", defaultValue = "admin",
            description = "The user name to log in to the admin with. Default: ${DEFAULT-VALUE}.")
    private String adminUser;

    @Option(names = "--password", paramLabel = "<password>",
            preprocessor = AttachedPassword.class,
            description = "The admin's password, at least 8 characters, for scripts. Without it you are asked for one, "
                    + "which keeps it out of your shell's history.")
    private String password;

    @Option(names = "--aquila-version", paramLabel = "<version>",
            description = "Build the site on another version of Aquila CMS than the usual one.")
    private String aquilaVersion;

    @Option(names = {"-h", "--help"}, usageHelp = true, description = "Show this help.")
    private boolean help;

    @ParentCommand
    private AquilaCli aquila;

    @Spec
    private CommandSpec spec;

    /**
     * Takes the value of {@code --password=...} exactly as it was typed. picocli refuses a value that looks like an
     * option ("-hunter22"), though after an equals sign it cannot be one. picocli calls this before it reads the value.
     */
    static class AttachedPassword implements IParameterPreprocessor {

        @Override
        public boolean preprocess(Stack<String> args, CommandSpec command, ArgSpec option, Map<String, Object> info) {
            // picocli's own check for an option given twice does not see the values taken here.
            if (option.getValue() != null) {
                throw new ParameterException(command.commandLine(), "--password is given twice");
            }
            if (!"=".equals(info.get("separator")) || args.isEmpty()) {
                return false; // "--password value": picocli goes on as usual
            }
            option.setValue(args.pop());
            return true;
        }
    }

    /** For the help: the modules in the catalogue, so that a new one needs no change here. */
    static class KnownModules implements Iterable<String> {

        @Override
        public Iterator<String> iterator() {
            return Catalogue.load().moduleNames().iterator();
        }
    }

    @Override
    public Integer call() {
        Catalogue catalogue = Catalogue.load();
        Names.checkSiteName(name);
        if (javaPackage == null) {
            javaPackage = Names.defaultPackage(name);
        } else {
            Names.checkPackage(javaPackage);
        }
        List<Catalogue.Module> modules = modules(catalogue);
        checkAdminUser();
        if (aquilaVersion == null) {
            aquilaVersion = catalogue.aquilaVersion();
        } else if (!VERSION.matcher(aquilaVersion).matches()) {
            throw new UsageError("\"" + aquilaVersion + "\" cannot be a version. Give --aquila-version one such as "
                    + catalogue.aquilaVersion() + ".");
        }
        Path directory = aquila.currentFolder().resolve(name);
        // SiteWriter checks this too, but nobody should type a password twice only to hear it then.
        SiteWriter.checkIsFree(directory);

        SiteWriter.write(new SiteSpec(name, Names.displayName(name), javaPackage, directory, modules, adminUser,
                passwordHash(), aquilaVersion));

        PrintWriter out = spec.commandLine().getOut();
        out.printf("Created %s (Aquila CMS %s)%n", name, aquilaVersion);
        out.printf("%n  cd %s%n  aquila run%n", name);
        out.printf("%nLog in to the admin as %s.%n", adminUser);
        return 0;
    }

    private List<Catalogue.Module> modules(Catalogue catalogue) {
        // A set: the same module twice is no mistake worth stopping for.
        return new LinkedHashSet<>(with).stream()
                .map(module -> catalogue.module(module).orElseThrow(() -> new UsageError(
                        "There is no module \"" + module + "\". Use --with and one of: "
                                + String.join(", ", catalogue.moduleNames()) + ".")))
                .toList();
    }

    private void checkAdminUser() {
        if (adminUser.isBlank()) {
            throw new UsageError("The admin's user name is empty. Give --admin-user a name, or leave it out for admin.");
        }
        if (adminUser.chars().anyMatch(Character::isISOControl)) {
            throw new UsageError("The admin's user name has a line break or another control character in it. "
                    + "Give --admin-user a plain name.");
        }
    }

    private String passwordHash() {
        if (password != null) {
            return Passwords.hash(password);
        }
        char[] typed = Passwords.ask(System.console());
        try {
            return Passwords.hash(CharBuffer.wrap(typed));
        } finally {
            Passwords.wipe(typed);
        }
    }
}
