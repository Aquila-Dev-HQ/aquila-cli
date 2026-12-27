package dev.aquilacms.cli;

import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A process and everything it started. The Maven Wrapper becomes Maven, and Maven starts the site in a Java of its own:
 * stopping only the first would leave the site running and its port taken.
 */
final class ProcessTree {

    /** How long a site gets to close its database and finish its requests. */
    private static final Duration POLITE_LIMIT = Duration.ofSeconds(15);
    private static final Duration FORCED_LIMIT = Duration.ofSeconds(5);
    private static final long PAUSE_MILLIS = 50;

    /** All that were ever seen, so also those whose parent is gone. Two threads may use it at once. */
    private final Set<ProcessHandle> seen = ConcurrentHashMap.newKeySet();

    ProcessTree(Process root) {
        seen.add(root.toHandle());
    }

    /**
     * Remembers the processes there are now. Call it while the tree grows: once a parent has ended, its children can no
     * longer be found through it.
     */
    void look() {
        // Through each one seen so far, not only the root, which may have ended.
        for (ProcessHandle one : seen) {
            one.descendants().forEach(seen::add);
        }
    }

    /** Asks all of them to end, waits a limited time and then forces the rest. Does nothing if all have ended. */
    void stop() {
        look();
        seen.forEach(ProcessHandle::destroy);
        if (!allEndWithin(POLITE_LIMIT)) {
            look();
            seen.forEach(ProcessHandle::destroyForcibly);
            allEndWithin(FORCED_LIMIT);
        }
    }

    private boolean allEndWithin(Duration limit) {
        long end = System.nanoTime() + limit.toNanos();
        while (seen.stream().anyMatch(ProcessHandle::isAlive)) {
            if (System.nanoTime() >= end) {
                return false;
            }
            try {
                Thread.sleep(PAUSE_MILLIS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false; // in a hurry: go on to the forcing
            }
        }
        return true;
    }
}
