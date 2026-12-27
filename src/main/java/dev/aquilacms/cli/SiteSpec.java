package dev.aquilacms.cli;

import java.nio.file.Path;
import java.util.List;

/**
 * Everything that was decided about a new site before the first file is written. The names have passed the checks of
 * {@link Names}; {@code passwordHash} is what the CMS reads, <code>{bcrypt}$2a$...</code>, never the password itself.
 */
record SiteSpec(
        String name,
        String displayName,
        String javaPackage,
        Path directory,
        List<Catalogue.Module> modules,
        String adminUser,
        String passwordHash,
        String aquilaVersion) {

    /** Java's own version would show the hash, and texts like this one end up in logs and error messages. */
    @Override
    public String toString() {
        return "SiteSpec[" + name + " in " + directory + ", package " + javaPackage + ", Aquila " + aquilaVersion + "]";
    }
}
