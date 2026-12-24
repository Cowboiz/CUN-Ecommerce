package com.cun.ecommerce.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.EnumerablePropertySource;

/** Runs in a separate process, because the profile finds its file relative to the working directory. */
class DevelopmentProfileTests {

    @Test
    void readsTheBackendPasswordsButNotTheAdministratorPassword(@TempDir Path root) throws Exception {
        var infrastructure = Files.createDirectory(root.resolve("infrastructure"));
        Files.writeString(infrastructure.resolve(".env"), "CUN_DB_ADMIN_PASSWORD=inventedAdmin\n");
        Files.writeString(infrastructure.resolve(".env.backend"), """
                CUN_DB_MIGRATION_PASSWORD=inventedMigration
                CUN_DB_APP_PASSWORD=inventedApp
                CUN_DB_PORT=1
                """);

        assertThat(settingsSeenFrom(Files.createDirectory(root.resolve("backend"))))
                .contains(
                        "SETTING CUN_DB_MIGRATION_PASSWORD",
                        "SETTING CUN_DB_APP_PASSWORD",
                        "SETTING CUN_DB_PORT",
                        "DATASOURCE inventedApp",
                        "FLYWAY inventedMigration")
                .doesNotContain("CUN_DB_ADMIN_PASSWORD", "inventedAdmin");
    }

    private static String settingsSeenFrom(Path workingDirectory) throws Exception {
        var output = workingDirectory.resolve("output.txt");
        var builder = new ProcessBuilder(
                        Path.of(System.getProperty("java.home"), "bin", "java").toString(), Reader.class.getName())
                .directory(workingDirectory.toFile())
                .redirectErrorStream(true)
                .redirectOutput(output.toFile());
        builder.environment().keySet().removeIf(name -> name.startsWith("CUN_") || name.startsWith("SPRING_"));
        builder.environment().put("CLASSPATH", System.getProperty("java.class.path"));
        var process = builder.start();
        try {
            assertThat(process.waitFor(60, TimeUnit.SECONDS)).isTrue();
        } finally {
            process.destroyForcibly();
        }
        var text = Files.readString(output);
        assertThat(process.exitValue()).as(text).isZero();
        return text;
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
            }
        }
    }
}
