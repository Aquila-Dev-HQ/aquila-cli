package dev.aquilacms.cli;

/**
 * A mistake by the person using the tool (a bad name, a folder that exists, a busy port). Throw it from anywhere:
 * {@link AquilaCli} prints the message alone, with no stack trace, and exits with code 2. So write the message for
 * that person.
 */
class UsageError extends RuntimeException {

    UsageError(String message) {
        super(message);
    }
}
