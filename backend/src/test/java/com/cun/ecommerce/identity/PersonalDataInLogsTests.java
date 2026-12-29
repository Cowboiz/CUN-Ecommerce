package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.ecommerce.CunApplication;
import com.cun.fixture.AccountEndpoints;
import com.cun.fixture.ApiClient;
import com.cun.fixture.ErrorEndpoints;
import com.cun.fixture.SeparateProcess;
import com.cun.fixture.TestDatabase;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;
import org.springframework.boot.builder.SpringApplicationBuilder;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sends a canary, a made-up value that exists nowhere else, through statements that PostgreSQL refuses, and searches for it
 * in the answers, the log of the application and the log of the server. Finding nothing is only worth something
 * together with the evidence that the errors were logged at all, and with the runs in which one protection is missing.
 *
 * <p>The application runs with its real log settings in a separate process, as in JsonLogTests.
 */
@Tag("database")
@Tag("container")
class PersonalDataInLogsTests {

    private static final String DRIVER_DETAIL =
            "--spring.datasource.hikari.data-source-properties.logServerErrorDetail=true";

    @TempDir
    Path directory;

    /** In every value that is sent. New for each test. */
    private String canary;

    private record Logs(String answers, String application, String server) {}

    @BeforeEach
    void newCanary() {
        canary = "canary" + UUID.randomUUID().toString().replace("-", "");
    }

    @AfterEach
    void removeAccounts() throws Exception {
        TestDatabase.removeAccounts();
    }

    @AfterAll
    static void controlDatabaseIsUntouched() throws Exception {
        TestDatabase.assertControlDatabaseIsUntouched();
    }

    @Test
    void refusedValuesAppearNowhere() throws Exception {
        var logs = run("refused");

        assertErrorsAreStillExplained(logs);
        assertHidden("answers", logs.answers());
        assertHidden("application", logs.application());
        assertHidden("server", logs.server());
    }

    @Test
    void withoutTheDriverSettingTheApplicationLogLeaks() throws Exception {
        var logs = run("refused", DRIVER_DETAIL);

        assertErrorsAreStillExplained(logs);
        // Hibernate, and the text of the driver for a batch.
        assertVisible(logs.application(), "(email)=(" + canary + "-1@example.test)", canary + "-2@example.test");
        assertThat(logs.application().contains("Batch entry")).isTrue();
        assertHidden("answers", logs.answers());
        assertHidden("server", logs.server());
    }

    @Test
    void withoutTheServerSettingTheServerLogLeaks() throws Exception {
        Logs logs;
        TestDatabase.setErrorDetailInServerLog(true);
        try {
            logs = run("refused");
        } finally {
            TestDatabase.setErrorDetailInServerLog(false);
        }

        assertErrorsAreStillExplained(logs);
        assertVisible(logs.server(), "(email)=(" + canary + "-1@example.test)", "{bcrypt}" + canary);
        assertThat(logs.server().contains("Failing row contains")).isTrue();
        assertHidden("answers", logs.answers());
        assertHidden("application", logs.application());
    }

    /** A known limit, not a goal. If this fails, a new version is better than documented: update SECURITY.md. */
    @Test
    void valueOfAWrongTypeStillReachesTheServerLog() throws Exception {
        var logs = run("cast");

        assertHidden("answers", logs.answers());
        assertThat(logs.answers()).startsWith("500 ");
        assertHidden("application", logs.application());
        assertThat(logs.application()).contains("SQLState 22P02");
        assertVisible(logs.server(), "invalid input syntax for type uuid: \"" + canary + "-1@example.test\"");
    }

    /** Settings that would print whole statements or their parameters. The canaries alone would not notice all of them. */
    @Test
    void serverLogsNoStatementsAndNoParameters() throws Exception {
        assertThat(TestDatabase.serverSettings(
                        "log_error_verbosity",
                        "log_statement",
                        "log_min_duration_statement",
                        "log_min_duration_sample",
                        "log_transaction_sample_rate",
                        "log_parameter_max_length",
                        "log_parameter_max_length_on_error",
                        "log_min_error_statement",
                        "debug_print_parse"))
                .containsExactly("terse", "none", "-1", "-1", "0", "-1", "0", "error", "off");
    }

    /** Without printing the text or the value. */
    private void assertHidden(String place, String text) {
        assertThat(text.toLowerCase(Locale.ROOT).contains(canary))
                .as("canary in: " + place)
                .isFalse();
    }

    private static void assertVisible(String text, String... leaks) {
        for (int i = 0; i < leaks.length; i++) {
            assertThat(text.contains(leaks[i])).as("expected leak %d", i).isTrue();
        }
    }

    private static void assertErrorsAreStillExplained(Logs logs) {
        assertThat(logs.answers().lines().map(line -> line.substring(0, 3)))
                .containsExactly("200", "500", "500", "500", "500", "500");
        assertThat(logs.answers().lines().skip(1).allMatch(line -> line.contains("\"code\":\"INTERNAL_ERROR\"")))
                .isTrue();

        var constraints = List.of(
                "user_account_email_key",
                "user_account_email_normalized",
                "user_account_email_length",
                "user_account_password_hash_encoded");
        for (var constraint : constraints) {
            assertThat(logs.server().contains(constraint))
                    .as("server: " + constraint)
                    .isTrue();
            assertThat(logs.application().contains(constraint))
                    .as("application: " + constraint)
                    .isTrue();
        }

        // Each error can be found by the request ID that the client has received.
        var entries = logs.application()
                .lines()
                .filter(line -> !line.isBlank())
                .map(JsonMapper.shared()::readTree)
                .toList();
        for (var expected :
                List.of("duplicate 23505", "capitals 23514", "too-long 23514", "unhashed 23514", "in-batch 23505")) {
            var parts = expected.split(" ");
            assertThat(entries).as(expected).anySatisfy(entry -> {
                assertThat(entry.path("requestId").asString("")).isEqualTo(parts[0]);
                assertThat(entry.at("/log/level").asString("")).isEqualTo("ERROR");
                assertThat(entry.at("/error/stack_trace").asString("")).contains("SQLState " + parts[1]);
            });
        }
    }

    private Logs run(String mode, String... settings) throws Exception {
        int before = TestDatabase.serverLog().length();
        var arguments = new ArrayList<>(List.of(mode, canary));
        arguments.addAll(List.of(settings));
        var output = SeparateProcess.outputOf(
                Application.class, directory, TestDatabase.settings(), arguments.toArray(String[]::new));
        // The last error of the run. The server writes its log a moment later than its answer.
        var last = mode.equals("cast") ? "invalid input syntax" : "uuidv7()";
        var end = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        String server;
        do {
            Thread.sleep(100);
            server = TestDatabase.serverLog().substring(before);
        } while (!server.contains(last) && System.nanoTime() < end);
        return new Logs(Files.readString(directory.resolve("answers.txt")), output, server);
    }

    /** Starts the application, sends the canary and stops. */
    static class Application {

        public static void main(String[] arguments) throws Exception {
            var canary = arguments[1];
            var settings = new ArrayList<>(List.of("--server.port=0", "--spring.config.location=classpath:/"));
            settings.addAll(List.of(arguments).subList(2, arguments.length));
            var answers = new ArrayList<String>();
            try (var context = new SpringApplicationBuilder(
                            CunApplication.class, ErrorEndpoints.class, AccountEndpoints.class)
                    .run(settings.toArray(String[]::new))) {
                var api = new ApiClient(context.getEnvironment().getProperty("local.server.port", Integer.class));
                var email = canary + "-1@example.test";
                var hash = "{bcrypt}" + canary;
                requireQuietLoggers();
                if (arguments[0].equals("cast")) {
                    answers.add(send(api, "/cast", "cast-uuid", email, hash, canary));
                } else {
                    answers.add(send(api, "", "accepted", email, hash, canary));
                    answers.add(send(api, "", "duplicate", email, hash, canary));
                    answers.add(send(api, "", "capitals", "A" + email, hash, canary));
                    answers.add(send(api, "", "too-long", "a".repeat(300) + email, hash, canary));
                    answers.add(send(api, "", "unhashed", "b" + email, canary, canary));
                    answers.add(send(api, "/batch", "in-batch", canary + "-2@example.test", hash, canary));
                }
            }
            Files.write(Path.of("answers.txt"), answers);
        }

        /** Below INFO, these print SQL parameters, results, headers, bodies, sessions or emails (M2_PLAN.md, section 7). */
        private static void requireQuietLoggers() {
            for (var name : List.of(
                    "org.hibernate.SQL",
                    "org.hibernate.orm.jdbc.bind",
                    "org.hibernate.orm.jdbc.extract",
                    "org.postgresql",
                    "org.springframework.jdbc.core",
                    "org.springframework.web",
                    "org.springframework.security",
                    "org.springframework.session",
                    "org.eclipse.angus.mail",
                    "jakarta.mail")) {
                if (LoggerFactory.getLogger(name).isDebugEnabled()) {
                    throw new IllegalStateException(name + " logs at DEBUG");
                }
            }
        }

        private static String send(ApiClient api, String path, String id, String email, String hash, String name) {
            var body = JsonMapper.shared().writeValueAsString(new AccountEndpoints.Input(email, hash, name));
            var answer =
                    api.post("/test/accounts" + path, body, "Content-Type", "application/json", "X-Request-ID", id);
            return answer.status() + " " + answer.headers() + " " + answer.body();
        }
    }
}
