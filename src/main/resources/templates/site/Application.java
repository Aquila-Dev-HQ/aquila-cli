package {{package}};

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Starts the site. {@code main} hands over to Spring Boot, which starts the web server inside this program.
 *
 * <p>{@code @SpringBootApplication} does two things. It sets up the libraries listed in {@code pom.xml}, the CMS among
 * them, with sensible defaults. And it searches this package and the packages below it for your own classes: Spring
 * creates one object of every class marked {@code @Controller}, {@code @Service} or {@code @Component}, and finds your
 * {@code @Entity} classes. So keep your classes in this package or below it; elsewhere they are not found.
 */
@SpringBootApplication
public class Application {

    public static void main(String[] args) {
        SpringApplication.run(Application.class, args);
    }
}
