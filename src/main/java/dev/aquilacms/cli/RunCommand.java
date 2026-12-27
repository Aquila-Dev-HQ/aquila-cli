package dev.aquilacms.cli;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;

import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParentCommand;
import picocli.CommandLine.Spec;

/**
 * {@code aquila run}: starts the site this folder belongs to and stops it again. It is {@code ./mvnw spring-boot:run}
 * (the site's own Maven script, which builds the site and starts it) with a check of the port before and the addresses
 * after.
 */
@Command(name = "run", description = "Run the site in this folder.")
class RunCommand implements Callable<Integer> {

    private static final boolean WINDOWS = System.getProperty("os.name").startsWith("Windows");
    /** How a Java that was stopped by Ctrl-C (SIGINT) or by "kill" (SIGTERM) ends: 128 plus the signal's number. */
    private static final Set<Integer> STOPPED = Set.of(130, 143);
    private static final Duration LOOK_EVERY = Duration.ofMillis(250);

    @Option(names = "--port", paramLabel = "<n>",
            description = "The port to run on. Default: the one in the site's application.yml, or else 8080.")
    private Integer chosenPort;

    @Option(names = {"-h", "--help"}, usageHelp = true, description = "Show this help.")
    private boolean help;

    @ParentCommand
    private AquilaCli aquila;

    @Spec
    private CommandSpec spec;

    /** Guards {@link #running}, so that a Ctrl-C while the site is being started cannot miss it. */
    private final Object starting = new Object();
    private volatile ProcessTree running;

    @Override
    public Integer call() throws Exception {
        if (chosenPort != null && (chosenPort < 1 || chosenPort > Ports.LAST)) {
            throw new UsageError("--port must be a number from 1 to " + Ports.LAST + ", such as 8080.");
        }
        Path site = Sites.find(aquila.currentFolder()).orElseThrow(() -> new UsageError(
                "This is not an Aquila site. Make one with: aquila new <name>"));
        ProcessBuilder command = command(site);
        int port = chosenPort != null ? chosenPort : Sites.port(site);
        checkIsFree(port);
        return run(site.getFileName().toString(), site, command, port);
    }

    private ProcessBuilder command(Path site) {
        // The Windows branch has never been tried.
        Path wrapper = site.resolve(WINDOWS ? "mvnw.cmd" : "mvnw");
        if (!Files.isRegularFile(wrapper)) {
            throw new UsageError("The site in " + site + " has no " + wrapper.getFileName() + ", which starts it. "
                    + "Copy mvnw, mvnw.cmd and .mvn from a new site, made elsewhere with: aquila new <name>");
        }
        if (!Files.isExecutable(wrapper)) {
            throw new UsageError(wrapper + " is not marked as a program. Do that with: chmod +x mvnw");
        }
        List<String> command = new ArrayList<>(List.of(wrapper.toString(), "spring-boot:run"));
        if (chosenPort != null) {
            command.add("-Dspring-boot.run.arguments=--server.port=" + chosenPort);
        }
        // inheritIO: the site writes to the terminal itself, so its colours stay and nothing has to be copied.
        ProcessBuilder builder = new ProcessBuilder(command).directory(site.toFile()).inheritIO();
        // The wrapper picks its Java by JAVA_HOME. Give it the one the tool runs on, which is known to be new enough.
        builder.environment().put("JAVA_HOME", System.getProperty("java.home"));
        return builder;
    }

    private static void checkIsFree(int port) {
        if (Ports.isFree(port)) {
            return;
        }
        if (port < 1024 && !Ports.answers(port)) {
            throw new UsageError("Port " + port + " is in use, or not open to you: ports below 1024 are often "
                    + "kept for the administrator. Try: aquila run --port " + freePortAfter(8079));
        }
        throw new UsageError("Port " + port + " is in use. Try: aquila run --port " + freePortAfter(port));
    }

    private static int freePortAfter(int port) {
        for (int other = Math.max(port, 1023) + 1; other <= Ports.LAST; other++) {
            if (Ports.isFree(other)) {
                return other;
            }
        }
        return 8080;
    }

    private int run(String name, Path site, ProcessBuilder command, int port)
            throws IOException, InterruptedException {
        // Java runs this thread when it is told to end from outside: by Ctrl-C, "kill" or a closed terminal.
        Thread whenStopped = new Thread(this::stopAndLeave, "stop-the-site");
        Runtime.getRuntime().addShutdownHook(whenStopped);
        boolean answered;
        boolean stopped;
        int exitCode;
        try {
            Process process;
            synchronized (starting) {
                process = command.start();
                running = new ProcessTree(process);
            }
            answered = waitUntilAnswers(process, port);
            if (answered) {
                sayWhereItIs(name, port);
            }
            exitCode = process.waitFor();
        } finally {
            // Usually there is nothing left. But if Maven alone was killed, the site is still running.
            if (running != null) {
                running.stop();
            }
            // Also after an exception: left in place, the thread would turn the tool's exit code into 0.
            stopped = !removeHook(whenStopped);
        }
        if (stopped || STOPPED.contains(exitCode)) {
            return 0; // the user stopped the site: that is how a run should end
        }
        if (exitCode != 0) {
            sayWhatWentWrong(name, site, answered);
        }
        return exitCode;
    }

    /** False if the site ended before it answered. No time limit: a first run may download for minutes. */
    private boolean waitUntilAnswers(Process process, int port) throws InterruptedException {
        while (process.isAlive()) {
            boolean answers = Ports.waitUntilAnswers(port, LOOK_EVERY);
            running.look();
            if (answers) {
                return true;
            }
        }
        return false;
    }

    private void sayWhereItIs(String name, int port) {
        PrintWriter out = spec.commandLine().getOut();
        // In one piece, so that no line of the site's own output gets in between.
        out.print(String.format("%s is running%n"
                + "  site:   http://localhost:%d/%n"
                + "  admin:  http://localhost:%d/cms/admin/%n"
                + "Press Ctrl-C to stop.%n", name, port, port));
        out.flush();
    }

    private void sayWhatWentWrong(String name, Path site, boolean answered) {
        PrintWriter err = spec.commandLine().getErr();
        Path localRepository = Path.of(System.getProperty("user.home"), ".m2", "repository");
        if (answered) {
            err.println(name + " stopped by itself. The reason is in the lines above.");
        } else if (Sites.aquilaIsMissing(site, localRepository)) {
            // -U: Maven remembers for a day that it did not find a package, and does not look again without it.
            err.println("Maven could not get the Aquila packages. Check the network and the Aquila versions in "
                    + "pom.xml, then try: ./mvnw -U compile");
        } else {
            err.println(name + " did not start. The reason is in the lines above.");
        }
    }

    /** False if Java is ending already, and the hook with it. */
    private static boolean removeHook(Thread hook) {
        try {
            return Runtime.getRuntime().removeShutdownHook(hook);
        } catch (IllegalStateException e) {
            return false;
        }
    }

    private void stopAndLeave() {
        synchronized (starting) {
            if (running != null) {
                running.stop();
            }
            // Java would now exit with 130 or 143, as if something had failed. halt ends it at once with our own code.
            // It keeps the lock, so that no site can be started any more.
            Runtime.getRuntime().halt(0);
        }
    }
}
