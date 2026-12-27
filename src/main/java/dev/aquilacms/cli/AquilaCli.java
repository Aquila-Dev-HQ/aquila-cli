package dev.aquilacms.cli;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.nio.charset.Charset;
import java.nio.file.Path;
import java.util.Properties;
import java.util.concurrent.Callable;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.HelpCommand;
import picocli.CommandLine.IVersionProvider;
import picocli.CommandLine.MissingParameterException;
import picocli.CommandLine.Model.ArgSpec;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Model.OptionSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.ScopeType;
import picocli.CommandLine.Spec;
import picocli.CommandLine.UnmatchedArgumentException;

/**
 * The {@code aquila} command: the root of all the others, and the one place where a command is registered and where
 * errors become messages and exit codes. picocli reads the annotations to learn each command's name, options and
 * help.
 *
 * <p>Exit codes: 0 success, 2 a user's mistake, 1 a fault in the tool. {@code aquila run} passes on the exit code of the
 * site it ran.
 */
@Command(
        name = "aquila",
        description = "Creates and runs Aquila CMS sites.",
        // Adds --help and --version.
        mixinStandardHelpOptions = true,
        versionProvider = AquilaCli.Version.class,
        // The commands, one class each. Add a new one here.
        subcommands = {NewCommand.class, RunCommand.class, HelpCommand.class})
public class AquilaCli implements Callable<Integer> {

    private static final int FAULT = 1;
    private static final int USERS_MISTAKE = 2;

    // INHERIT: every command accepts --debug too, and sets this same field.
    @Option(names = "--debug", scope = ScopeType.INHERIT,
            description = "Show the stack trace if the tool itself fails.")
    private boolean debug;

    @Spec
    private CommandSpec spec;

    private final Path currentFolder;

    private AquilaCli(Path currentFolder) {
        this.currentFolder = currentFolder;
    }

    /** The folder the command works in. Commands ask here, so that a test can give them another one. */
    Path currentFolder() {
        return currentFolder;
    }

    public static void main(String[] args) {
        // The terminal's own character set, which is not always the one Java uses for files.
        Charset terminal = Charset.forName(System.getProperty("stdout.encoding", Charset.defaultCharset().name()));
        System.exit(run(args,
                new PrintWriter(System.out, true, terminal),
                new PrintWriter(System.err, true, terminal)));
    }

    /** Runs one command line and returns the exit code. */
    static int run(String[] args, PrintWriter out, PrintWriter err) {
        // An empty path is the folder the program was started in; absolute, because messages show it.
        return run(Path.of("").toAbsolutePath(), args, out, err);
    }

    /**
     * The same in another folder, and with more commands registered: tests use the first to stay out of this
     * repository, and the second to make a command fail on purpose.
     */
    static int run(Path currentFolder, String[] args, PrintWriter out, PrintWriter err, Object... extraCommands) {
        AquilaCli root = new AquilaCli(currentFolder);
        CommandLine commandLine = new CommandLine(root);
        for (Object command : extraCommands) {
            commandLine.addSubcommand(command);
        }
        // Off: picocli would replace an argument @name by the content of that file, and @@name by @name, which also
        // changes a password that begins so.
        commandLine.setExpandAtFiles(false);
        // These settings reach the commands registered so far, so they come after the registering.
        commandLine.setOut(out);
        commandLine.setErr(err);
        // The command line itself is wrong: an unknown command or option, a missing value.
        commandLine.setParameterExceptionHandler((error, ignored) -> {
            Object command = error.getCommandLine().getCommand();
            if (command instanceof NewCommand) {
                err.println(messageWithoutValues(error));
                return USERS_MISTAKE;
            }
            if (command instanceof RunCommand || !(error instanceof UnmatchedArgumentException unknown)) {
                err.println(error.getMessage());
            } else {
                err.println(firstUnknown(unknown));
            }
            UnmatchedArgumentException.printSuggestions(error, err);
            err.println(command instanceof RunCommand
                    ? "Run 'aquila help run' to see its options."
                    : "Run 'aquila help' to see what it can do.");
            return USERS_MISTAKE;
        });
        // A command threw while it ran.
        commandLine.setExecutionExceptionHandler((error, failed, parsed) -> {
            if (error instanceof UsageError) {
                err.println(error.getMessage());
                return USERS_MISTAKE;
            }
            String message = error.getMessage() != null ? error.getMessage() : error.getClass().getSimpleName();
            err.println("aquila: " + message);
            if (root.debug) {
                error.printStackTrace(err);
            }
            return FAULT;
        });
        try {
            return commandLine.execute(args);
        } finally {
            out.flush();
            err.flush();
        }
    }

    /**
     * What is wrong with the command line of {@code aquila new}, in our own words: picocli's messages repeat what the
     * user typed, and any of that may be a password. Only the names of our own options and parameters are safe to show.
     */
    private static String messageWithoutValues(ParameterException error) {
        if (error instanceof MissingParameterException missing && !missing.getMissing().isEmpty()) {
            ArgSpec first = missing.getMissing().getFirst();
            if (!(first instanceof OptionSpec option)) {
                return "Something is missing: " + first.paramLabel() + ". 'aquila help new' shows what to type.";
            }
            if (option.longestName().equals("--password")) {
                return "--password has no value. A password that begins with - must follow an equals sign: "
                        + "--password=<password>. Or leave --password out, and you are asked for one.";
            }
            return option.longestName() + " has no value. 'aquila help new' lists the options.";
        }
        return "There is an unknown option, an option given twice or an argument too many. Put a password that has "
                + "spaces in quotes. 'aquila help new' lists the options.";
    }

    /**
     * Names the first thing that {@code aquila} itself did not understand, and only the name of it. If "new" is
     * mistyped or comes too late ("aquila nwe shop --password=..."), picocli takes the whole line for unknown and would
     * repeat it, password and all.
     */
    private static String firstUnknown(UnmatchedArgumentException error) {
        // Up to the value that may be attached to it: --name=value, -nvalue.
        Matcher name = Pattern.compile("--[\\w-]*|-\\w?|[\\w-]*").matcher(error.getUnmatched().getFirst());
        name.lookingAt(); // always true: the last alternative also matches nothing
        return "There is no command or option '" + name.group() + "' here.";
    }

    /**
     * Refuses a Java older than the tool needs. {@link Launcher} makes the same check, with the same words, before
     * this class is even loaded.
     */
    static void checkJava(int feature) {
        String problem = Launcher.javaProblem(feature, Launcher.origin());
        if (problem != null) {
            throw new UsageError(problem);
        }
    }

    /** "aquila" with no command: show what there is. */
    @Override
    public Integer call() {
        spec.commandLine().usage(spec.commandLine().getOut());
        return 0;
    }

    /** What --version prints. */
    static class Version implements IVersionProvider {

        @Override
        public String[] getVersion() throws IOException {
            // The build writes the tool's own version; the catalogue says what the tool creates.
            Properties properties = new Properties();
            // A file inside the jar, read from the classpath.
            try (InputStream in = AquilaCli.class.getResourceAsStream("version.properties")) {
                properties.load(in);
            }
            return new String[] {"aquila " + properties.getProperty("tool.version")
                    + " (creates Aquila CMS " + Catalogue.load().aquilaVersion() + " sites)"};
        }
    }
}
