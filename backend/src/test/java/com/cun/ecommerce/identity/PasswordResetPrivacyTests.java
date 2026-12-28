package com.cun.ecommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.cun.ecommerce.CunApplication;
import com.cun.fixture.ApiClient.Answer;
import com.cun.fixture.Browser;
import com.cun.fixture.MailServer;
import com.cun.fixture.MailServer.Behaviour;
import com.cun.fixture.SeparateProcess;
import com.cun.fixture.TestDatabase;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sends made-up values through every outcome of a password reset and searches for them, for the token, its hash, the session ID,
 * the CSRF token and both password hashes in the answers, the audit log and the logs of the application and the server
 * (ID-30). As in LoginPrivacyTests.
 */
@Tag("database")
@Tag("container")
class PasswordResetPrivacyTests {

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

    private record Run(String log, String serverLog, String entries, List<String> secrets) {

        List<Integer> visible() {
            var text = (log + serverLog + entries).toLowerCase(Locale.ROOT);
            var visible = new ArrayList<Integer>();
            for (int i = 0; i < secrets.size(); i++) {
                if (text.contains(secrets.get(i).toLowerCase(Locale.ROOT))) {
                    visible.add(i);
                }
            }
            return visible;
        }
    }

    @Test
    void valuesOfAResetStayWhereTheyBelong() throws Exception {
        var run = run();

        assertThat(run.visible()).as("numbers of visible secrets").isEmpty();
        // Not vacuous: every outcome is in the log and can be found from its request.
        for (var line : List.of(
                "sent|Reset link sent",
                "unknown|Reset link not sent: unknown address",
                "refused|Reset link not sent",
                "failing|Reset link not sent",
                "done|Password reset",
                "undone|Request failed")) {
            var parts = line.split("\\|");
            assertThat(run.log().lines())
                    .as(line)
                    .anyMatch(it -> it.contains("privacy-" + parts[0]) && it.contains(parts[1]));
        }
        assertThat(run.log()).contains("org.eclipse.angus.mail", "SQLState 23514");
        assertThat(run.serverLog()).contains("no_entry");
        assertThat(run.entries()).contains("PASSWORD_RESET").hasLineCount(1);
    }

    /** Somebody searches for another problem and switches everything on. Mail stays quiet, because its own level is set. */
    @Test
    void detailedLogOfTheRestDoesNotShowEmails() throws Exception {
        var run = run("--logging.level.root=debug", "--logging.level.org.springframework.web=info");

        assertThat(run.log()).contains("\"DEBUG\"");
        assertThat(run.visible()).as("numbers of visible secrets").isEmpty();
    }

    /** Why the setting exists: this is what the mail library would write. */
    @Test
    void withoutTheSettingTheLogOfTheMailLibraryLeaks() throws Exception {
        var run = run("--logging.level.org.eclipse.angus.mail=trace");

        // The address, and the beginning of the token.
        assertThat(run.visible()).contains(0, 1);
    }

    private Run run(String... settings) throws Exception {
        var canary = UUID.randomUUID().toString().replace("-", "");
        int before = TestDatabase.serverLog().length();
        // Not as an argument: at DEBUG, Hibernate prints the command line at the start.
        Files.writeString(directory.resolve("canary.txt"), canary);
        var log = SeparateProcess.outputOf(Application.class, directory, TestDatabase.settings(), settings);
        var end = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (!TestDatabase.serverLog().substring(before).contains("no_entry") && System.nanoTime() < end) {
            Thread.sleep(100);
        }
        assertThat(Files.readAllLines(directory.resolve("answers.txt")))
                .containsExactly(
                        "sent 202",
                        "unknown 202",
                        "refused 202",
                        "failing 202",
                        "bad-values 400",
                        "bad-json 400",
                        "bad-password 400",
                        "bad-token 400",
                        "undone 500",
                        "done 204",
                        "used 400");
        var secrets = new ArrayList<>(List.of(canary));
        secrets.addAll(Files.readAllLines(directory.resolve("secrets.txt")));
        assertThat(secrets).hasSize(8).allMatch(secret -> secret.length() >= 20);
        return new Run(
                log,
                TestDatabase.serverLog().substring(before),
                Files.readString(directory.resolve("entries.txt")),
                secrets);
    }

    /** Starts the application, sends the canary and stops. */
    static class Application {

        private static final List<String> ANSWERS = new ArrayList<>();
        private static Browser browser;

        public static void main(String[] arguments) throws Exception {
            var canary = Files.readString(Path.of("canary.txt"));
            var email = "mail" + canary + "@example.test";
            var password = "pass" + canary;
            var newPassword = "new" + canary;
            var secrets = new ArrayList<String>();
            var mail = new MailServer();
            var settings = new ArrayList<>(List.of(
                    "--server.port=0",
                    "--spring.config.location=classpath:/",
                    "--spring.mail.host=localhost",
                    "--spring.mail.port=" + mail.port(),
                    "--cun.identity.email.from=CUN <no-reply@cun.test>",
                    "--cun.identity.email.site=https://shop.example.test"));
            settings.addAll(List.of(arguments));
            try (mail;
                    var context =
                            new SpringApplicationBuilder(CunApplication.class).run(settings.toArray(String[]::new))) {
                var owner = new JdbcTemplate(
                        context.getBean(Flyway.class).getConfiguration().getDataSource());
                owner.execute("TRUNCATE audit_log, auth_throttle, spring_session, spring_session_attributes");
                var hash = "{bcrypt}" + new BCryptPasswordEncoder(4).encode(password);
                owner.update(
                        "INSERT INTO user_account (id, email, password_hash, display_name) VALUES (uuidv7(), ?, ?, 'An')",
                        email,
                        hash);
                browser = new Browser(context.getEnvironment().getProperty("local.server.port", Integer.class), false);
                browser.login(email, password);
                browser.me();

                keep("sent", "password-reset-requests", Map.of("email", email), canary);
                var token = mail.await(1).text().replaceAll("(?s).*#token=(\\S+).*", "$1");
                keep("unknown", "password-reset-requests", Map.of("email", "x" + email), canary);
                // One after the other, because each needs its own behaviour of the mail server.
                Thread.sleep(500);
                var links = "SELECT token_hash FROM password_reset_token";
                var stored = owner.queryForObject(
                        "SELECT encode(token_hash, 'hex') FROM password_reset_token", String.class);
                // The failures replace the link; the first one must work below.
                for (var behaviour : List.of(Behaviour.REFUSING, Behaviour.FAILING_AT_THE_END)) {
                    var old = owner.queryForObject(links, byte[].class);
                    int connections = mail.connections();
                    mail.behave(behaviour);
                    keep(
                            behaviour == Behaviour.REFUSING ? "refused" : "failing",
                            "password-reset-requests",
                            Map.of("email", email),
                            canary);
                    while (mail.connections() == connections) {
                        Thread.sleep(10);
                    }
                    Thread.sleep(500);
                    owner.update("UPDATE password_reset_token SET token_hash = ?", old);
                }

                keep("bad-values", "password-reset-requests", Map.of("email", email + "@"), canary);
                send(
                        "bad-json",
                        "password-resets",
                        "{\"token\":\"" + token + "\",\"newPassword\":\"" + newPassword,
                        canary);
                keep("bad-password", "password-resets", Map.of("token", token, "newPassword", email), canary);
                keep("bad-token", "password-resets", Map.of("token", canary, "newPassword", newPassword), canary);
                owner.execute("ALTER TABLE audit_log ADD CONSTRAINT no_entry CHECK (false) NOT VALID");
                try {
                    keep("undone", "password-resets", Map.of("token", token, "newPassword", newPassword), canary);
                } finally {
                    owner.execute("ALTER TABLE audit_log DROP CONSTRAINT no_entry");
                }
                // The mail library breaks long lines, so it never prints the whole token at once.
                secrets.addAll(
                        List.of(token.substring(0, 20), token, stored, hash, browser.session(), browser.token()));
                keep("done", "password-resets", Map.of("token", token, "newPassword", newPassword), canary);
                keep("used", "password-resets", Map.of("token", token, "newPassword", newPassword), canary);
                secrets.add(owner.queryForObject("SELECT password_hash FROM user_account", String.class));
                Files.write(
                        Path.of("entries.txt"), owner.queryForList("SELECT a::text FROM audit_log a", String.class));
                owner.execute("TRUNCATE audit_log, auth_throttle, spring_session, spring_session_attributes");
            }
            Files.write(Path.of("secrets.txt"), secrets);
            Files.write(Path.of("answers.txt"), ANSWERS);
        }

        private static void keep(String name, String path, Map<String, String> body, String canary) {
            send(name, path, JsonMapper.shared().writeValueAsString(body), canary);
        }

        /** Checks here, so that a failure cannot print the values. */
        private static void send(String name, String path, String body, String canary) {
            if (browser.token() == null) {
                browser.me();
            }
            Answer answer =
                    browser.send(HttpMethod.POST, "/api/v1/auth/" + path, body, "X-Request-ID", "privacy-" + name);
            var text = answer.headers() + " " + answer.body();
            if (text.contains(canary) || text.contains("$2a$")) {
                throw new AssertionError("The answer '" + name + "' shows a secret");
            }
            ANSWERS.add(name + " " + answer.status());
        }
    }
}
