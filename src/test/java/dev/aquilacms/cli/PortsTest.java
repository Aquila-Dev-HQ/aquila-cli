package dev.aquilacms.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.time.Duration;

import org.junit.jupiter.api.Test;

class PortsTest {

    private static final Duration SHORT = Duration.ofMillis(300);

    @Test
    void aPortIsFreeOnceItsProgramIsGone() throws Exception {
        int port;
        try (ServerSocket taken = new ServerSocket(0)) {
            port = taken.getLocalPort();
            assertThat(Ports.isFree(port)).isFalse();
            assertThat(Ports.waitUntilAnswers(port, SHORT)).isTrue();
        }
        assertThat(Ports.isFree(port)).isTrue();

        long start = System.nanoTime();
        assertThat(Ports.waitUntilAnswers(port, SHORT)).isFalse();
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isBetween(SHORT, Duration.ofSeconds(5));
    }

    /** As many development servers do. The site wants the port on every address, so this is in its way too. */
    @Test
    void aPortTakenOnlyOnTheLoopbackAddressIsNotFree() throws IOException {
        try (ServerSocket taken = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            assertThat(Ports.isFree(taken.getLocalPort())).isFalse();
        }
    }
}
