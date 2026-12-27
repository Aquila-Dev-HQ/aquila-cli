package dev.aquilacms.cli;

import java.io.File;
import java.io.IOException;

/**
 * Where "java -jar" starts: it checks that this Java is new enough, then hands over to {@link AquilaCli}.
 *
 * <p>This one file is compiled for Java 8 (see the compiler plugin in pom.xml), because an old Java cannot even load a
 * class built for a newer one. So it must use nothing newer than Java 8, and it may not name another class of the tool
 * in code, only as text: the compiler has not built them yet when it compiles this file.
 */
public final class Launcher {

    /** The oldest Java the tool, and Aquila itself, run on. Keep it equal to maven.compiler.release in pom.xml. */
    static final int NEEDED_JAVA = 25;

    private Launcher() {
    }

    public static void main(String[] args) throws Exception {
        int found = featureOf(System.getProperty("java.specification.version"));
        String problem = javaProblem(found, origin());
        if (problem != null) {
            System.err.println(problem);
            System.exit(2); // the exit code for a user's mistake
        }
        // Reflection: look the class up by name and call its main method.
        Class.forName("dev.aquilacms.cli.AquilaCli")
                .getMethod("main", String[].class)
                .invoke(null, (Object) args);
    }

    /**
     * What is wrong with running on this Java, as one line for the user; null if nothing is. {@code origin} says where
     * it came from, see {@link #origin()}.
     */
    static String javaProblem(int found, String origin) {
        if (found >= NEEDED_JAVA) {
            return null;
        }
        return "aquila: Java " + NEEDED_JAVA + " or newer is needed, but this is Java " + found
                + ", from " + origin + ". Set JAVA_HOME to a newer JDK.";
    }

    /** Where this Java came from: JAVA_HOME, which the launcher scripts look at first, or the path. */
    static String origin() {
        return origin(System.getProperty("java.home"), System.getenv("JAVA_HOME"));
    }

    static String origin(String home, String javaHome) {
        if (javaHome != null && !javaHome.isEmpty()) {
            try {
                // Canonical: with links followed, because JAVA_HOME is often a link to the JDK in use.
                File chosen = new File(javaHome).getCanonicalFile();
                File used = new File(home).getCanonicalFile();
                // Java 8 reports the folder "jre" inside the JDK.
                if (used.equals(chosen) || used.equals(new File(chosen, "jre"))) {
                    return "JAVA_HOME (" + javaHome + ")";
                }
            } catch (IOException e) {
                // Then it cannot be told apart, and the path is named below together with the folder.
            }
        }
        return "the path (" + home + ")";
    }

    /** "1.8" (Java 8 and before numbered themselves so) is 8; "25" is 25. */
    static int featureOf(String specificationVersion) {
        String number = specificationVersion.startsWith("1.")
                ? specificationVersion.substring(2)
                : specificationVersion;
        return Integer.parseInt(number);
    }
}
