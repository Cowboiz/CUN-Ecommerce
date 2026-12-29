package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.ecommerce.CunApplication;
import com.cun.fixture.ApiClient;
import com.cun.fixture.Canaries;
import com.cun.fixture.SeparateProcess;
import com.cun.fixture.TestDatabase;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sends made-up values through every outcome of a registration, and searches for them in the answers and in the logs of the
 * application and the server. The application runs with its real log settings in a separate process. PersonalDataInLogsTests
 * shows that the same search does find a leak.
 */
@Tag("database")
@Tag("container")
class RegistrationPrivacyTests {

    @TempDir
    Path directory;

    @AfterEach
    void removeAccounts() throws Exception {
        TestDatabase.removeAccounts();
    }

    @AfterAll
    static void controlDatabaseIsUntouched() throws Exception {
        TestDatabase.assertControlDatabaseIsUntouched();
    }

    @Test
    void valuesOfARegistrationStayWhereTheyBelong() throws Exception {
        var canary = UUID.randomUUID().toString().replace("-", "");
        int before = TestDatabase.serverLog().length();
        var log = SeparateProcess.outputOf(Application.class, directory, TestDatabase.settings(), canary);
        var end = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (!TestDatabase.serverLog().substring(before).contains("no_customer") && System.nanoTime() < end) {
            Thread.sleep(100);
        }
        var serverLog = TestDatabase.serverLog().substring(before);

        var answers = Files.readAllLines(directory.resolve("answers.txt"));
        assertThat(answers)
                .extracting(line -> line.substring(0, 3))
                .containsExactly("201", "409", "400", "400", "500", "429");
        var hash = Files.readString(directory.resolve("hash.txt"));
        assertThat(hash.startsWith("{bcrypt}$2a$12$")).as("form of the hash").isTrue();

        // Only the first answer shows the owner the address and the name. Nothing shows a password or a hash.
        // Only the kind and the place, so that a failure does not print the values.
        var values = new Canaries();
        values.add("email", "mail" + canary);
        values.add("name", "Name" + canary);
        values.add("password", "pass" + canary);
        values.add("hash", hash);
        values.add("any value", canary);
        values.add("start of a hash", "{bcrypt}$2a$");
        assertThat(values.in(answers.getFirst())).as("first answer").containsExactly("email", "name", "any value");
        assertThat(values.in(String.join("\n", answers.subList(1, answers.size()))))
                .as("other answers")
                .isEmpty();
        assertThat(values.in(log)).as("application log").isEmpty();
        assertThat(values.in(serverLog)).as("server log").isEmpty();

        // The failure can still be explained, with the request ID that the client has.
        assertThat(serverLog).contains("no_customer");
        var entries = log.lines()
                .filter(line -> !line.isBlank())
                .map(JsonMapper.shared()::readTree)
                .toList();
        assertThat(entries).anySatisfy(entry -> {
            assertThat(entry.path("requestId").asString("")).isEqualTo("broken-role");
            assertThat(entry.at("/log/level").asString("")).isEqualTo("ERROR");
            assertThat(entry.at("/error/stack_trace").asString("")).contains("SQLState 23514", "AccountInsertionImpl");
        });
        for (var id : List.of("accepted", "duplicate", "bad-values", "bad-json", "broken-role", "too-many")) {
            assertThat(entries).as(id).anySatisfy(entry -> {
                assertThat(entry.path("requestId").asString("")).isEqualTo(id);
                assertThat(entry.path("path").asString("")).isEqualTo("/api/v1/auth/register");
            });
        }
    }

    /** Starts the application with a limit of three, sends the canary and stops. */
    static class Application {

        public static void main(String[] arguments) throws Exception {
            var canary = arguments[0];
            var email = "mail" + canary + "@example.test";
            var password = "pass" + canary;
            var name = "Name" + canary;
            var answers = new ArrayList<String>();
            try (var context = new SpringApplicationBuilder(CunApplication.class)
                    .run(
                            "--server.port=0",
                            "--spring.config.location=classpath:/",
                            "--cun.identity.registrations-per-address.attempts=3")) {
                var api = new ApiClient(context.getEnvironment().getProperty("local.server.port", Integer.class));
                var owner = new JdbcTemplate(
                        context.getBean(Flyway.class).getConfiguration().getDataSource());
                owner.execute("TRUNCATE auth_throttle");
                answers.add(send(api, "accepted", json(email, password, name)));
                Files.writeString(
                        Path.of("hash.txt"),
                        owner.queryForObject(
                                "SELECT password_hash FROM user_account WHERE email = ?", String.class, email));
                answers.add(send(api, "duplicate", json(email, password, name)));
                answers.add(send(api, "bad-values", json(email + "@", password.repeat(3), name.repeat(4))));
                answers.add(send(api, "bad-json", json(email, password, name) + canary));
                owner.execute("ALTER TABLE user_role ADD CONSTRAINT no_customer CHECK (role <> 'CUSTOMER') NOT VALID");
                try {
                    answers.add(send(api, "broken-role", json("x" + email, password, name)));
                } finally {
                    owner.execute("ALTER TABLE user_role DROP CONSTRAINT no_customer");
                }
                answers.add(send(api, "too-many", json("y" + email, password, name)));
                owner.execute("TRUNCATE auth_throttle");
            }
            Files.write(Path.of("answers.txt"), answers);
        }

        private static String json(String email, String password, String name) {
            return JsonMapper.shared()
                    .writeValueAsString(Map.of("email", email, "password", password, "displayName", name));
        }

        private static String send(ApiClient api, String id, String body) {
            var answer =
                    api.post("/api/v1/auth/register", body, "Content-Type", "application/json", "X-Request-ID", id);
            return answer.status() + " " + answer.headers() + " " + answer.body();
        }
    }
}
