package dev.aquilacms.cli;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.time.Duration;

/** Is a port of this machine free, and does something answer on it? */
final class Ports {

    static final int LAST = 65535;

    private static final long PAUSE_MILLIS = 100;

    private Ports() {
    }

    /** Can a site be started on this port? */
    static boolean isFree(int port) {
        // Asked first, because macOS lets a program take a port "on every address" that another one already holds on
        // localhost alone.
        if (answers(port)) {
            return false;
        }
        try (ServerSocket attempt = new ServerSocket(port)) {
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /** Does a program on this machine accept connections on the port at this moment? */
    static boolean answers(int port) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("localhost", port), 1000);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /** Waits until something answers on the port; false if nothing has within the limit. */
    static boolean waitUntilAnswers(int port, Duration limit) throws InterruptedException {
        long end = System.nanoTime() + limit.toNanos();
        while (!answers(port)) {
            if (System.nanoTime() >= end) {
                return false;
            }
            Thread.sleep(PAUSE_MILLIS);
        }
        return true;
    }
}
