package com.cun.ecommerce.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.fixture.SeparateProcess;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.EnumerablePropertySource;

/** Runs in a separate process, because the profile finds its file relative to the working directory. */
class DevelopmentProfileTests {

    @Test
    void readsTheBackendPasswordsOnlyAndListensOnThisComputerOnly(@TempDir Path root) throws Exception {
        var infrastructure = Files.createDirectory(root.resolve("infrastructure"));
        Files.writeString(infrastructure.resolve(".env"), "CUN_DB_ADMIN_PASSWORD=inventedAdmin\n");
        Files.writeString(infrastructure.resolve(".env.backend"), """
                CUN_DB_MIGRATION_PASSWORD=inventedMigration
                CUN_DB_APP_PASSWORD=inventedApp
                CUN_DB_PORT=1
                CUN_SMTP_PORT=2525
                """);

        assertThat(SeparateProcess.outputOf(Reader.class, Files.createDirectory(root.resolve("backend"))))
                .contains(
                        "SETTING CUN_DB_MIGRATION_PASSWORD",
                        "SETTING CUN_DB_APP_PASSWORD",
                        "SETTING CUN_DB_PORT",
                        "DATASOURCE inventedApp",
                        "FLYWAY inventedMigration",
                        "ADDRESS localhost",
                        "COOKIE CUN_SESSION false",
                        "MAIL localhost 2525")
                .doesNotContain("CUN_DB_ADMIN_PASSWORD", "inventedAdmin");
    }

    /** Loads the settings as the application does, without starting the application or connecting to a database. */
    static class Reader {

        @Configuration
        static class NoBeans {}

        public static void main(String[] arguments) {
            try (var context = new SpringApplicationBuilder(NoBeans.class)
                    .web(WebApplicationType.NONE)
                    .profiles("dev")
                    .run()) {
                var environment = context.getEnvironment();
                environment.getPropertySources().stream()
                        .filter(EnumerablePropertySource.class::isInstance)
                        .flatMap(source -> Arrays.stream(((EnumerablePropertySource<?>) source).getPropertyNames()))
                        .filter(name -> name.startsWith("CUN_"))
                        .forEach(name -> System.out.println("SETTING " + name));
                System.out.println("DATASOURCE " + environment.getProperty("spring.datasource.password"));
                System.out.println("FLYWAY " + environment.getProperty("spring.flyway.password"));
                System.out.println("ADDRESS " + environment.getProperty("server.address"));
                System.out.println("MAIL " + environment.getProperty("spring.mail.host") + " "
                        + environment.getProperty("spring.mail.port"));
                System.out.println("COOKIE " + environment.getProperty("server.servlet.session.cookie.name") + " "
                        + environment.getProperty("server.servlet.session.cookie.secure"));
            }
        }
    }
}
