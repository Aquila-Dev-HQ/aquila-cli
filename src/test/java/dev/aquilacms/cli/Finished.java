package dev.aquilacms.cli;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Test support: a command that was run to its end, and everything it printed. */
record Finished(int exitCode, String output) {

    /** Runs the packaged tool, which exists once Maven's "package" phase is over: in *IT classes only. */
    static Finished jar(Path folder, String... args) throws IOException, InterruptedException {
        return run(folder, 1, jarCommand(args));
    }

    /** The command line that starts the packaged tool. */
    static List<String> jarCommand(String... args) {
        List<String> command = new ArrayList<>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-jar", Path.of("target", "aquila-cli.jar").toAbsolutePath().toString()));
        command.addAll(List.of(args));
        return command;
    }

    static Finished run(Path folder, int minutes, List<String> command) throws IOException, InterruptedException {
        // The output goes to a file, so that a command that hangs cannot make the reading of it hang too.
        // It is in the command's own folder, which is in the test's temp folder.
        Path log = Files.createTempFile(folder, "aquila-it", ".log");
        Process process = null;
        try {
            process = new ProcessBuilder(command)
                    .directory(folder.toFile())
                    .redirectErrorStream(true)
                    .redirectInput(new File("/dev/null"))
                    .redirectOutput(log.toFile())
                    .start();
            boolean ended = process.waitFor(minutes, TimeUnit.MINUTES);
            String output = Files.readString(log, StandardCharsets.UTF_8);
            if (!ended) {
                throw new AssertionError(command.getFirst() + " did not end in " + minutes + " min:\n" + output);
            }
            return new Finished(process.exitValue(), output);
        } finally {
            if (process != null) {
                new ProcessTree(process).stop();
            }
            Files.deleteIfExists(log);
        }
    }
}
