package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.ecommerce.CunApplication;
import com.cun.ecommerce.config.RoleEndpoints;
import com.cun.fixture.ApiClient.Answer;
import com.cun.fixture.Browser;
import com.cun.fixture.SeparateProcess;
import com.cun.fixture.TestDatabase;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/**
 * Sends made-up values through an audited action that succeeds, one that is undone because its entry is refused, and one without
 * the table. Searches for them, for the session ID, the CSRF token and the hash in the entries, the answers and the logs of the
 * application and the server (ID-30). As in LoginPrivacyTests.
 */
@Tag("database")
@Tag("container")
class AuditPrivacyTests {

    /** Made up. In the format that a request ID may have. */
    private static final String PHONE = "0901234567";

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

    /** With the JSON log of the packaged application, and with the text log of the profile "dev". */
    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "role-endpoints     | \"requestId\":\"ID\"      | \"correlationId\":\"ID\"",
                "role-endpoints,dev | [ID]                    | [ID]"
            })
    void auditedActionLeavesNoPersonalData(String profiles, String requestId, String correlationId) throws Exception {
        var canary = UUID.randomUUID().toString().replace("-", "");
        int before = TestDatabase.serverLog().length();
        var log = SeparateProcess.outputOf(Application.class, directory, TestDatabase.settings(), canary, profiles);
        var end = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (!TestDatabase.serverLog().substring(before).contains("\"audit_log\" does not exist")
                && System.nanoTime() < end) {
            Thread.sleep(100);
        }
        var serverLog = TestDatabase.serverLog().substring(before);

        assertThat(Files.readAllLines(directory.resolve("answers.txt")))
                .containsExactly("done 200", "refused 500", "no-table 500");
        var entries = Files.readString(directory.resolve("entries.txt"));
        var secrets = new ArrayList<>(Files.readAllLines(directory.resolve("secrets.txt")));
        // Hash, session ID, CSRF token. A failure must not print them either.
        assertThat(secrets.size()).isEqualTo(3);
        assertThat(secrets.contains("") || secrets.contains("null")).isFalse();
        secrets.add(canary);
        for (var secret : secrets) {
            assertThat((entries + log + serverLog).toLowerCase(Locale.ROOT).contains(secret.toLowerCase(Locale.ROOT)))
                    .as("secret %d is in an entry or a log", secrets.indexOf(secret))
                    .isFalse();
        }

        // A request ID can hold personal data too. By contract it is in the technical log, but it must not reach the
        // database.
        assertThat(log).contains(PHONE + "-done", PHONE + "-refused", PHONE + "-no-table");
        assertThat(entries + serverLog).doesNotContain(PHONE);

        // The entry still leads to the lines of its request: only these have its correlation ID.
        var correlation = entries.strip().split("\t")[1];
        assertThat(log.lines().filter(line -> line.contains(correlation)))
                .isNotEmpty()
                .allMatch(line -> line.contains(correlationId.replace("ID", correlation)))
                .allMatch(line -> line.contains(requestId.replace("ID", PHONE + "-done")));

        // Not vacuous: the entry was really there, and both failures can be explained.
        assertThat(entries).contains("PASSWORD_CHANGED").hasLineCount(1);
        assertThat(serverLog).contains("no_entry", "\"audit_log\" does not exist");
        assertThat(log).contains("SQLState 23514", "SQLState 42P01");
    }

    /** Starts the application, sends the canary and stops. */
    static class Application {

        private static final List<String> ANSWERS = new ArrayList<>();

        public static void main(String[] arguments) throws Exception {
            var canary = arguments[0];
            var email = "mail" + canary + "@example.test";
            var password = "pass" + canary;
            try (var context = new SpringApplicationBuilder(CunApplication.class)
                    .profiles(arguments[1].split(","))
                    .run("--server.port=0", "--spring.config.location=classpath:/")) {
                var owner = new JdbcTemplate(
                        context.getBean(Flyway.class).getConfiguration().getDataSource());
                owner.execute("TRUNCATE audit_log, auth_throttle, spring_session, spring_session_attributes");
                var hash = "{bcrypt}" + new BCryptPasswordEncoder(4).encode(password);
                owner.update(
                        "INSERT INTO user_account (id, email, password_hash, display_name) VALUES (uuidv7(), ?, ?, ?)",
                        email,
                        hash,
                        "Name" + canary);
                owner.update("INSERT INTO user_role (user_id, role) SELECT id, 'ADMIN' FROM user_account");

                var browser =
                        new Browser(context.getEnvironment().getProperty("local.server.port", Integer.class), false);
                browser.login(email, password);
                browser.me();
                Files.write(Path.of("secrets.txt"), List.of(hash, browser.session(), browser.token()));

                keep("done", browser, canary);
                Files.write(
                        Path.of("entries.txt"),
                        owner.queryForList(
                                "SELECT a::text || E'\\t' || correlation_id FROM audit_log a", String.class));

                owner.execute("ALTER TABLE audit_log ADD CONSTRAINT no_entry CHECK (false) NOT VALID");
                try {
                    keep("refused", browser, canary);
                } finally {
                    owner.execute("ALTER TABLE audit_log DROP CONSTRAINT no_entry");
                }
                owner.execute("ALTER TABLE audit_log RENAME TO gone");
                try {
                    keep("no-table", browser, canary);
                } finally {
                    owner.execute("ALTER TABLE gone RENAME TO audit_log");
                }
                owner.execute("TRUNCATE audit_log, auth_throttle, spring_session, spring_session_attributes");
            }
            Files.write(Path.of("answers.txt"), ANSWERS);
        }

        /** Checks the answer here, so that a failure cannot print the values. */
        private static void keep(String name, Browser browser, String canary) {
            var content = "\"" + name + " 0907654321 1 Example Street " + canary + "\"";
            Answer answer = browser.send(
                    HttpMethod.POST, RoleEndpoints.PATH + "/admin/name", content, "X-Request-ID", PHONE + "-" + name);
            if ((answer.headers() + " " + answer.body()).contains(canary)) {
                throw new AssertionError("The answer '" + name + "' shows a secret");
            }
            ANSWERS.add(name + " " + answer.status());
        }
    }
}
