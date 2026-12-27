package dev.aquilacms.cli;

import java.util.Arrays;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import javax.lang.model.SourceVersion;

/**
 * The rules for the names a new site is given: its own name (the folder and the Maven artifact id), the name the admin
 * shows, and the Java package of its classes. A name that breaks a rule is a {@link UsageError} that says which.
 */
final class Names {

    private static final Pattern SITE_NAME = Pattern.compile("[a-z][a-z0-9-]*");
    private static final int LONGEST_SITE_NAME = 50;

    private Names() {
    }

    static void checkSiteName(String name) {
        if (name.isEmpty()) {
            throw new UsageError("The site name is empty. Try something like my-site.");
        }
        if (!SITE_NAME.matcher(name).matches()) {
            throw badSiteName(name, "use lower-case letters, digits and hyphens, starting with a letter");
        }
        if (name.endsWith("-")) {
            throw badSiteName(name, "it cannot end with a hyphen");
        }
        if (name.contains("--")) {
            throw badSiteName(name, "it cannot have two hyphens in a row");
        }
        if (name.length() > LONGEST_SITE_NAME) {
            throw badSiteName(name, "it can be at most " + LONGEST_SITE_NAME + " characters");
        }
    }

    private static UsageError badSiteName(String name, String why) {
        return new UsageError("\"" + name + "\" cannot be a site name: " + why + ".");
    }

    /** "my-site" becomes "My Site". Expects a name that passed {@link #checkSiteName}. */
    static String displayName(String name) {
        return Arrays.stream(name.split("-"))
                .map(word -> Character.toUpperCase(word.charAt(0)) + word.substring(1))
                .collect(Collectors.joining(" "));
    }

    /**
     * The package a site gets when none is asked for: "my-site" becomes "com.example.mysite". Expects a name that
     * passed {@link #checkSiteName}. A good site name can still be a Java word ("new"), which no package may contain.
     */
    static String defaultPackage(String name) {
        String last = name.replace("-", "");
        if (SourceVersion.isKeyword(last)) {
            throw new UsageError("\"" + last + "\" is a reserved word in Java, so com.example." + last
                    + " cannot be a package. Choose one with --package, for example --package com.example." + last
                    + "site.");
        }
        return "com.example." + last;
    }

    /** Checks a package the user typed. */
    static void checkPackage(String javaPackage) {
        // -1 keeps the empty parts at the end, so that "com.acme." is caught.
        String[] parts = javaPackage.split("\\.", -1);
        if (parts.length < 2) {
            throw badPackage(javaPackage, "it needs at least two parts, such as com.acme");
        }
        if (parts[0].equals("java")) {
            // The JVM refuses to load a class of such a package from anywhere but the JDK itself.
            throw badPackage(javaPackage, "only Java's own packages may begin with \"java\"");
        }
        for (String part : parts) {
            if (part.isEmpty()) {
                throw badPackage(javaPackage, "it has an empty part (a dot too many)");
            }
            // isIdentifier says yes to "int": it only looks at the characters. isKeyword covers that.
            if (SourceVersion.isKeyword(part)) {
                throw badPackage(javaPackage, "\"" + part + "\" is a reserved word in Java");
            }
            if (!SourceVersion.isIdentifier(part)) {
                throw badPackage(javaPackage, "\"" + part + "\" is not a legal Java name");
            }
        }
    }

    private static UsageError badPackage(String javaPackage, String why) {
        return new UsageError("\"" + javaPackage + "\" cannot be a Java package: " + why + ".");
    }
}
