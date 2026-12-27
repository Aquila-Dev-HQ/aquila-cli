package {{package}};

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Checks that the site starts. {@code @SpringBootTest} starts the whole application for the test, though without
 * opening a port. The properties replace those of {@code application.yml}: the database is in memory, so the test
 * begins with an empty one and never touches your data. The site does not start without a hash of the admin's password,
 * so the test brings one of its own: it passes also when the real one is not in {@code application.yml} but in an
 * environment variable. "{noop}" marks a password that is not hashed; never use it outside a test.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:test;DB_CLOSE_DELAY=-1",
        "aquila.cms.media.storage-path=target/test-media",
        "aquila.cms.admin.password-hash={noop}test-only"})
class ApplicationTest {

    /** Empty on purpose: if the application cannot start, the test fails before it gets here. */
    @Test
    void theApplicationStarts() {
    }
}
