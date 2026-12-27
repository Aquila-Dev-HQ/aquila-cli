package dev.aquilacms.cli;

import java.io.File;
import java.io.IOException;
import java.net.CookieManager;
import java.net.HttpCookie;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

/** Test support: a generated site that is running, and the few HTTP calls the tests make to it. */
final class RunningSite implements AutoCloseable {

    private static final Duration START_LIMIT = Duration.ofSeconds(180);

    private final int port;
    /** Null for a site that something else started. */
    private final Process process;
    /** The browser of whoever logged in last; it holds the session cookie. */
    private HttpClient admin;

    private RunningSite(int port, Process process) {
        this.port = port;
        this.process = process;
    }

    /** Starts the site with its own Maven Wrapper and waits until it answers. Its output is in the message if not. */
    static RunningSite start(Path site, int port) throws IOException, InterruptedException {
        if (Ports.answers(port)) {
            throw new IllegalStateException("Port " + port + " is in use by another program");
        }
        Path log = site.resolveSibling(site.getFileName() + ".log");
        Process process = new ProcessBuilder("./mvnw", "-q", "spring-boot:run",
                "-Dspring-boot.run.arguments=--server.port=" + port)
                .directory(site.toFile())
                .redirectErrorStream(true)
                .redirectInput(new File("/dev/null"))
                .redirectOutput(log.toFile())
                .start();
        RunningSite running = new RunningSite(port, process);
        boolean started = false;
        try {
            long end = System.nanoTime() + START_LIMIT.toNanos();
            while (!Ports.answers(port)) {
                if (!process.isAlive() || System.nanoTime() > end) {
                    throw new AssertionError("The site did not start:\n"
                            + Files.readString(log, StandardCharsets.UTF_8));
                }
                Thread.sleep(250);
            }
            started = true;
            return running;
        } finally {
            if (!started) {
                running.close();
            }
        }
    }

    /** The same helpers for a site that something else started, and stops. */
    static RunningSite at(int port) {
        return new RunningSite(port, null);
    }

    /** The port to start a site on: a free one, or the one given to Maven with -Daquila.test.port=8082. */
    static int testPort() throws IOException {
        Integer chosen = Integer.getInteger("aquila.test.port");
        if (chosen != null) {
            return chosen;
        }
        try (ServerSocket any = new ServerSocket(0)) {
            return any.getLocalPort();
        }
    }

    HttpResponse<String> get(String path) throws IOException, InterruptedException {
        try (HttpClient visitor = HttpClient.newHttpClient()) {
            return send(visitor, request(path).GET());
        }
    }

    /**
     * Logs in as the admin's login screen does and returns the status. After a 200, {@link #getAsAdmin} uses this
     * login; a login that fails leaves an earlier one as it was.
     */
    int login(String user, String password) throws IOException, InterruptedException {
        // The cookie manager keeps cookies between calls, as a browser does.
        CookieManager cookies = new CookieManager();
        HttpClient browser = HttpClient.newBuilder().cookieHandler(cookies).build();
        send(browser, request("/cms/api/admin/config").GET());
        String token = cookies.getCookieStore().getCookies().stream()
                .filter(cookie -> cookie.getName().equals("CMS-XSRF-TOKEN"))
                .map(HttpCookie::getValue)
                .findFirst()
                .orElseThrow(() -> new AssertionError("The site set no CMS-XSRF-TOKEN cookie"));
        int status = send(browser, request("/cms/api/admin/login")
                .header("Content-Type", "application/json")
                .header("X-CMS-XSRF-TOKEN", token)
                .POST(HttpRequest.BodyPublishers.ofString(
                        "{\"username\":" + json(user) + ",\"password\":" + json(password) + "}"))).statusCode();
        if (status == 200) {
            admin = browser;
        }
        return status;
    }

    HttpResponse<String> getAsAdmin(String path) throws IOException, InterruptedException {
        if (admin == null) {
            throw new IllegalStateException("Log in first");
        }
        return send(admin, request(path).GET());
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).timeout(Duration.ofSeconds(30));
    }

    private static HttpResponse<String> send(HttpClient client, HttpRequest.Builder request)
            throws IOException, InterruptedException {
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String json(String text) {
        return '"' + text.replace("\\", "\\\\").replace("\"", "\\\"") + '"';
    }

    @Override
    public void close() {
        if (process == null) {
            return;
        }
        new ProcessTree(process).stop();
        if (Ports.answers(port)) {
            throw new AssertionError("The site was stopped, but port " + port + " still answers");
        }
    }
}
